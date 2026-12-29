package com.arkade.core.coins

import com.arkade.core.assets.Asset
import com.arkade.core.assets.AssetId
import com.arkade.core.assets.AssetRequirement
import com.arkade.core.bitcoin.Network
import com.arkade.core.contracts.ArkContract
import com.arkade.core.contracts.ArkPaymentContract
import com.arkade.core.fees.ArkTxWeightEstimator
import com.arkade.core.secureRandom
import com.arkade.core.taproot.taprootDescriptor
import com.arkade.core.toXOnlyPubKey
import com.ionspin.kotlin.bignum.decimal.toBigDecimal
import fr.acinq.bitcoin.ByteVector
import fr.acinq.bitcoin.OutPoint
import fr.acinq.bitcoin.TxId
import fr.acinq.bitcoin.TxOut
import fr.acinq.bitcoin.toSatoshi
import io.ktor.util.date.getTimeMillis
import io.ktor.util.sha256
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DefaultCoinSelectorTest {
    private val serverPubKey = "03aad52d58162e9eefeafc7ad8a1cdca8060b5f01df1e7583362d052e266208f88"
    private val userPubKey = "030192e796452d6df9697c280542e1560557bcf79a347d925895043136225c7cb4"
    private val coinSelector = DefaultCoinSelector()

    @Test
    fun should_select_exact_coin_when_available() {
        runTest {
            val coins = listOf(createCoin(5000L), createCoin(6000L))
            val targetAmount = 5000L
            val dustAmount = 546L

            val selectedCoins = coinSelector.select(coins, targetAmount, dustAmount, 0)

            assertEquals(1, selectedCoins.size)
            assertEquals(
                targetAmount,
                selectedCoins
                    .first()
                    .txOut.amount.sat,
            )
        }
    }

    @Test
    fun should_select_exact_coin_when_available_with_respect_to_weight() {
        runTest {
            var coins = listOf(createCoin(5000L), createCoin(6000L))
            val targetAmount = 5000L
            val dustAmount = 546L

            var selectedCoins = coinSelector.select(coins, targetAmount, dustAmount, 0, maxInputsWeightUnits = 1 * COIN_WU)

            assertEquals(1, selectedCoins.size)
            assertEquals(
                targetAmount,
                selectedCoins
                    .first()
                    .txOut.amount.sat,
            )

            coins = listOf(createCoin(6000L), createCoin(5000L))

            selectedCoins = coinSelector.select(coins, targetAmount, dustAmount, 0, maxInputsWeightUnits = 1 * COIN_WU)

            assertEquals(1, selectedCoins.size)
            assertEquals(
                targetAmount,
                selectedCoins
                    .first()
                    .txOut.amount.sat,
            )

            coins = listOf(createCoin(15000L), createCoin(6000L), createCoin(1000L), createCoin(1000L), createCoin(5000L))

            selectedCoins = coinSelector.select(coins, targetAmount, dustAmount, 0, maxInputsWeightUnits = 1 * COIN_WU)

            assertEquals(1, selectedCoins.size)
            assertEquals(
                targetAmount,
                selectedCoins
                    .first()
                    .txOut.amount.sat,
            )
        }
    }

    @Test
    fun should_select_target_amount_satisfying_coin_at_any_position_with_respect_to_weight() {
        runTest {
            val coins = listOf(createCoin(1000L), createCoin(5000L))
            val targetAmount = 4000L
            val dustAmount = 546L

            val selectedCoins = coinSelector.select(coins, targetAmount, dustAmount, 0, maxInputsWeightUnits = 1 * COIN_WU)

            assertTrue {
                selectedCoins
                    .first()
                    .txOut.amount.sat > targetAmount
            }
        }
    }

    @Test
    fun should_select_as_many_coins_at_unavoidable_sub_dust_change_with_respect_to_weight() {
        runTest {
            val coins = listOf(createCoin(5100L), createCoin(1000L))
            val targetAmount = 5000L
            val dustAmount = 546L

            val throwable =
                assertFails {
                    coinSelector.select(coins, targetAmount, dustAmount, 1, 1, maxInputsWeightUnits = 1 * COIN_WU)
                }
            assertEquals("Not enough funds to create transaction: $targetAmount", throwable.message)
        }
    }

    @Test
    fun should_select_greedily_with_change_above_dust() {
        runTest {
            val coins =
                listOf(
                    createCoin(8000),
                    createCoin(5000),
                    createCoin(3000),
                )
            val targetAmount = 7000L
            val dustAmount = 546L

            val selectedCoins = coinSelector.select(coins, targetAmount, dustAmount, 0)

            assertEquals(1, selectedCoins.size)
            assertEquals(
                8000,
                selectedCoins
                    .first()
                    .txOut.amount.sat,
            )
        }
    }

    @Test
    fun should_select_greedily_with_respect_to_weight() {
        runTest {
            val coins =
                listOf(
                    createCoin(2000),
                    createCoin(1500),
                    createCoin(3000),
                    createCoin(4000),
                )
            val targetAmount = 7000L
            val dustAmount = 546L

            val selectedCoins = coinSelector.select(coins, targetAmount, dustAmount, 0, maxInputsWeightUnits = 2 * COIN_WU)

            assertEquals(2, selectedCoins.size)
            assertEquals(
                targetAmount,
                selectedCoins.sumOf { coin -> coin.txOut.amount.sat },
            )
        }
    }

    @Test
    fun should_throw_when_balance_is_not_sufficient() {
        runTest {
            val coins = listOf(createCoin(3000), createCoin(2000))
            val targetAmount = 10000L
            val dustAmount = 546L

            val throwable =
                assertFails {
                    coinSelector.select(coins, targetAmount, dustAmount, 0)
                }
            assertEquals("Not enough funds to create transaction: $targetAmount", throwable.message)
        }
    }

    @Test
    fun should_throw_when_no_coins_available() {
        runTest {
            val coins = listOf<ArkCoin>()
            val targetAmount = 1000L
            val dustAmount = 546L

            val throwable =
                assertFails {
                    coinSelector.select(coins, targetAmount, dustAmount, 0)
                }
            assertEquals("Not enough funds to create transaction: $targetAmount", throwable.message)
        }
    }

    @Test
    fun should_find_better_combination_to_avoid_sub_dust_change() {
        runTest {
            val coins = listOf(createCoin(5000), createCoin(3000), createCoin(2000))
            val targetAmount = 4800L
            val dustAmount = 546L

            val selectedCoins = coinSelector.select(coins, targetAmount, dustAmount, 1)

            val selectedAmount = selectedCoins.sumOf { coin -> coin.txOut.amount.sat }

            val change = selectedAmount - targetAmount

            assertTrue("Change $change should be zero or above dust threshold $dustAmount") {
                change >= dustAmount || change == 0L
            }
        }
    }

    @Test
    fun should_allow_sub_dust_change_when_op_return_slot_available() {
        runTest {
            val coins = listOf(createCoin(5000), createCoin(3000))
            val targetAmount = 4800L
            val dustAmount = 546L

            val selectedCoins = coinSelector.select(coins, targetAmount, dustAmount, 0)

            assertEquals(1, selectedCoins.size)
            assertEquals(
                5000,
                selectedCoins
                    .first()
                    .txOut.amount.sat,
            )
        }
    }

    @Test
    fun should_select_coins_with_asset_when_asset_required() {
        runTest {
            val assetId = AssetId.create(sha256(secureRandom()), 0)
            val coins =
                listOf(
                    createCoinWithAssets(5000, listOf(Asset(assetId.toString(), 100.toBigDecimal()))),
                    createCoin(3000),
                )
            val targetAmount = 1000L
            val dustAmount = 546L

            val requirements = listOf(AssetRequirement(assetId, 50L))
            val selectedCoins = coinSelector.select(coins, targetAmount, requirements, dustAmount, 0)

            assertEquals(1, selectedCoins.size)
            assertNotNull(selectedCoins.first().assets)
        }
    }

    @Test
    fun should_select_target_amount_satisfying_asset_coin_at_any_position_with_respect_to_weight() {
        runTest {
            val assetId = AssetId.create(sha256(secureRandom()), 0)

            val coins =
                listOf(
                    createCoinWithAssets(1000, listOf(Asset(assetId.toString(), 1.toBigDecimal()))),
                    createCoinWithAssets(4000, listOf(Asset(assetId.toString(), 100.toBigDecimal()))),
                )

            val requirements = listOf(AssetRequirement(assetId, 50))
            val targetAmount = 4000L
            val dustAmount = 546L

            val selectedCoins = coinSelector.select(coins, targetAmount, requirements, dustAmount, 0, maxInputsWeightUnits = 1 * COIN_WU)

            assertEquals(1, selectedCoins.size)
            assertTrue {
                selectedCoins
                    .first()
                    .txOut.amount.sat >= targetAmount
            }
        }
    }

    @Test
    fun should_select_additional_bitcoins_when_asset_coins_have_insufficient_bitcoins() {
        runTest {
            val assetId = AssetId.create(sha256(secureRandom()), 0)
            val coins = listOf(createCoinWithAssets(500, listOf(Asset(assetId.toString(), 100.toBigDecimal()))), createCoin(3000))

            val requirements = listOf(AssetRequirement(assetId, 50))
            val targetAmount = 2000L

            val selectedCoins = coinSelector.select(coins, targetAmount, requirements, DUST_THRESHOLD, 0)

            assertEquals(2, selectedCoins.size)
        }
    }

    @Test
    fun should_throw_when_asset_funds_insufficient() {
        runTest {
            val assetId = AssetId.create(sha256(secureRandom()), 0)
            val coins =
                listOf(
                    createCoinWithAssets(5000, listOf(Asset(assetId.toString(), 30.toBigDecimal()))),
                    createCoin(3000),
                )

            val requirements = listOf(AssetRequirement(assetId, 50))
            val targetAmount = 1000L

            val throwable =
                assertFails {
                    coinSelector.select(coins, targetAmount, requirements, DUST_THRESHOLD, 0)
                }

            assertEquals(
                "Not enough $assetId funds: have ${coins.first().assets?.first()?.amount?.longValue()}, need ${requirements.first().amount}",
                throwable.message,
            )
        }
    }

    @Test
    fun should_select_multiple_coins_for_multiple_assets() {
        runTest {
            val assetId = AssetId.create(sha256(secureRandom()), 0)
            val assetId1 = AssetId.create(sha256(secureRandom()), 0)
            val coins =
                listOf(
                    createCoinWithAssets(2000, listOf(Asset(assetId.toString(), 100.toBigDecimal()))),
                    createCoinWithAssets(
                        3000,
                        listOf(
                            Asset(assetId1.toString(), 200.toBigDecimal()),
                        ),
                    ),
                    createCoin(4000),
                )

            val requirements =
                listOf(
                    AssetRequirement(assetId, 50),
                    AssetRequirement(assetId1, 100),
                )

            val targetAmount = 1000L

            val selectedCoins = coinSelector.select(coins, targetAmount, requirements, DUST_THRESHOLD, 0)

            assertEquals(2, selectedCoins.size)
        }
    }

    @Test
    fun should_fallback_to_standard_selection_with_no_asset_requirements() {
        runTest {
            val coins = listOf(createCoin(5000))
            val targetAmount = 3000L
            val selectedCoins = coinSelector.select(coins, targetAmount, emptyList(), DUST_THRESHOLD, 0)
            assertEquals(1, selectedCoins.size)
        }
    }

    @Test
    fun should_respect_weight_budget_when_target_is_reachable_within_budget() {
        runTest {
            val coins =
                listOf(
                    createCoin(5000),
                    createCoin(3000),
                    createCoin(2000),
                )

            val targetAmount = 7000L

            val selectedCoins = coinSelector.select(coins, targetAmount, DUST_THRESHOLD, 0, maxInputsWeightUnits = 2 * COIN_WU)

            assertTrue { selectedCoins.size <= 2 }

            assertTrue { selectedCoins.sumOf { coin -> coin.txOut.amount.sat } >= 7000 }
        }
    }

    @Test
    fun should_throw_when_target_needs_more_weight_than_budget() {
        runTest {
            val coins =
                buildList {
                    (0 until 10).forEach { _ ->
                        add(createCoin(1000))
                    }
                }

            val targetAmount = 6000L

            assertFailsWith<TooManyInputsException> {
                coinSelector.select(coins, targetAmount, DUST_THRESHOLD, 0, maxInputsWeightUnits = 4 * COIN_WU)
            }
        }
    }

    @Test
    fun should_throw_when_balance_is_insufficient_under_budget() {
        runTest {
            val coins =
                listOf(
                    createCoin(1000),
                    createCoin(1000),
                )

            val targetAmount = 5000L

            val throwable =
                assertFails {
                    coinSelector.select(coins, targetAmount, DUST_THRESHOLD, 0, maxInputsWeightUnits = 1 * COIN_WU)
                }
            assertEquals("Not enough funds to create transaction: $targetAmount", throwable.message)
        }
    }

    @Test
    fun should_respect_weight_budget_across_asset_and_bitcoins() {
        runTest {
            val assetId = AssetId.create(sha256(secureRandom()), 0)
            val coins =
                listOf(
                    createCoinWithAssets(500, listOf(Asset(assetId.toString(), 100.toBigDecimal()))),
                    createCoin(3000),
                )
            val requirements = listOf(AssetRequirement(assetId, 50))
            val targetAmount = 2000L

            assertFailsWith<TooManyInputsException> {
                coinSelector.select(coins, targetAmount, requirements, DUST_THRESHOLD, 0, maxInputsWeightUnits = 1 * COIN_WU)
            }
        }
    }

    @Test
    fun should_select_an_asset_coin_that_satisfy_requirements_from_among_similar_assets_with_different_amounts() {
        runTest {
            val assetId = AssetId.create(sha256(secureRandom()), 0)
            val assetId1 = AssetId.create(sha256(secureRandom()), 0)

            val coins =
                listOf(
                    createCoinWithAssets(
                        2000,
                        listOf(
                            Asset(assetId.toString(), 10.toBigDecimal()),
                            Asset(assetId.toString(), 20.toBigDecimal()),
                            Asset(assetId.toString(), 100.toBigDecimal()),
                            Asset(assetId1.toString(), 100.toBigDecimal()),
                        ),
                    ),
                    createCoinWithAssets(
                        4000,
                        listOf(
                            Asset(assetId.toString(), 400.toBigDecimal()),
                            Asset(assetId.toString(), 200.toBigDecimal()),
                            Asset(assetId1.toString(), 100.toBigDecimal()),
                            Asset(assetId1.toString(), 100.toBigDecimal()),
                        ),
                    ),
                )

            val requirements = listOf(AssetRequirement(assetId, 50))
            val targetAmount = 2000L

            val selectedCoins =
                coinSelector.select(
                    coins,
                    targetAmount,
                    requirements,
                    DUST_THRESHOLD,
                    0,
                    maxInputsWeightUnits = 1 * COIN_WU,
                )

            assertEquals(1, selectedCoins.size)
            assertEquals(
                targetAmount,
                selectedCoins
                    .first()
                    .txOut.amount.sat,
            )
        }
    }

    @Test
    fun should_select_an_asset_coin_that_satisfy_requirements_from_among_coins_with_similar_assets_with_different_amount() {
        runTest {
            val assetId = AssetId.create(sha256(secureRandom()), 0)

            val coins =
                listOf(
                    createCoinWithAssets(
                        2000,
                        listOf(
                            Asset(assetId.toString(), 10.toBigDecimal()),
                        ),
                    ),
                    createCoinWithAssets(
                        4000,
                        listOf(
                            Asset(assetId.toString(), 20.toBigDecimal()),
                        ),
                    ),
                    createCoinWithAssets(
                        2000,
                        listOf(
                            Asset(assetId.toString(), 100.toBigDecimal()),
                        ),
                    ),
                )

            val requirements = listOf(AssetRequirement(assetId, 50))
            val targetAmount = 2000L

            val selectedCoins =
                coinSelector.select(
                    coins,
                    targetAmount,
                    requirements,
                    DUST_THRESHOLD,
                    0,
                    maxInputsWeightUnits = 1 * COIN_WU,
                )

            assertEquals(1, selectedCoins.size)
            assertEquals(
                100L,
                selectedCoins
                    .first()
                    .assets
                    ?.first()
                    ?.amount
                    ?.longValue(),
            )
        }
    }

    @Test
    fun should_reject_fallback_selections_that_produce_forbidden_sub_dust_change() {
        runTest {
            val coins = List(6) { createCoin(600L) }
            val targetAmount = 3500L
            val dustAmount = 1000L

            val throwable =
                assertFails {
                    coinSelector.select(
                        availableCoins = coins,
                        targetAmount = targetAmount,
                        dustThreshold = dustAmount,
                        currentSubDustOutputs = 0,
                        maxOpReturnOutputs = 0,
                    )
                }
            assertEquals("Not enough funds to create transaction: $targetAmount", throwable.message)
        }
    }

    @Test
    fun should_reject_capped_fallback_selections_that_produce_forbidden_sub_dust_change() {
        runTest {
            val coins = List(6) { createCoin(600L) }
            val targetAmount = 3500L
            val dustAmount = 1000L

            val throwable =
                assertFails {
                    coinSelector.select(
                        availableCoins = coins,
                        targetAmount = targetAmount,
                        dustThreshold = dustAmount,
                        currentSubDustOutputs = 0,
                        maxOpReturnOutputs = 0,
                        maxInputsWeightUnits = 6 * COIN_WU,
                    )
                }
            assertEquals("Not enough funds to create transaction: $targetAmount", throwable.message)
        }
    }

    @Test
    fun should_throw_too_many_inputs_exception_when_weight_limit_prevents_selecting_sufficient_assets() {
        runTest {
            val assetId = AssetId.create(sha256(secureRandom()), 0)
            val coins =
                listOf(
                    createCoinWithAssets(2000, listOf(Asset(assetId.toString(), 20.toBigDecimal()))),
                    createCoinWithAssets(2000, listOf(Asset(assetId.toString(), 30.toBigDecimal()))),
                )

            val requirements = listOf(AssetRequirement(assetId, 50))
            val targetAmount = 2000L

            assertFailsWith<TooManyInputsException> {
                coinSelector.select(
                    availableCoins = coins,
                    targetAmount = targetAmount,
                    assetRequirements = requirements,
                    dustThreshold = DUST_THRESHOLD,
                    currentSubDustOutputs = 0,
                    maxInputsWeightUnits = 1 * COIN_WU,
                )
            }
        }
    }

    @Test
    fun should_select_larger_coin_when_smaller_prefix_exceeds_weight_budget() {
        runTest {
            val coins = listOf(createCoin(1000L), createCoin(6000L))
            val targetAmount = 5000L
            val dustAmount = 546L

            val selectedCoins = coinSelector.select(coins, targetAmount, dustAmount, 0, maxInputsWeightUnits = 1 * COIN_WU)

            assertEquals(1, selectedCoins.size)
            assertEquals(
                6000L,
                selectedCoins
                    .first()
                    .txOut.amount.sat,
            )
        }
    }

    @Test
    fun should_select_larger_asset_coin_when_ascending_prefix_exceeds_weight_budget() {
        runTest {
            val assetId = AssetId.create(sha256(secureRandom()), 0)
            val coins =
                listOf(
                    createCoinWithAssets(2000, listOf(Asset(assetId.toString(), 1.toBigDecimal()))),
                    createCoinWithAssets(2000, listOf(Asset(assetId.toString(), 100.toBigDecimal()))),
                )

            val requirements = listOf(AssetRequirement(assetId, 50))
            val targetAmount = 2000L

            val selectedCoins =
                coinSelector.select(
                    availableCoins = coins,
                    targetAmount = targetAmount,
                    assetRequirements = requirements,
                    dustThreshold = DUST_THRESHOLD,
                    currentSubDustOutputs = 0,
                    maxInputsWeightUnits = 1 * COIN_WU,
                )

            assertEquals(1, selectedCoins.size)
            assertEquals(
                100L,
                selectedCoins
                    .first()
                    .assets
                    ?.first()
                    ?.amount
                    ?.longValue(),
            )
        }
    }

    @Test
    fun should_throw_too_many_inputs_exception_when_single_asset_coin_exceeds_weight_budget() {
        runTest {
            val assetId = AssetId.create(sha256(secureRandom()), 0)
            val coin = createCoinWithAssets(2000, listOf(Asset(assetId.toString(), 100.toBigDecimal())))
            val coinWu = ArkTxWeightEstimator.getInputWeightUnits(coin)

            val requirements = listOf(AssetRequirement(assetId, 50))

            assertFailsWith<TooManyInputsException> {
                coinSelector.select(
                    availableCoins = listOf(coin),
                    targetAmount = 2000L,
                    assetRequirements = requirements,
                    dustThreshold = DUST_THRESHOLD,
                    currentSubDustOutputs = 0,
                    maxInputsWeightUnits = coinWu - 1,
                )
            }
        }
    }

    @Test
    fun should_check_weight_of_retained_coins_across_distinct_asset_requirements() {
        runTest {
            val assetIdA = AssetId.create(sha256(secureRandom()), 0)
            val assetIdB = AssetId.create(sha256(secureRandom()), 1)

            val coinA = createCoinWithAssets(1000, listOf(Asset(assetIdA.toString(), 100.toBigDecimal())))
            val coinB = createCoinWithAssets(1000, listOf(Asset(assetIdB.toString(), 100.toBigDecimal())))

            val coinWu = ArkTxWeightEstimator.getInputWeightUnits(coinA)
            val requirements =
                listOf(
                    AssetRequirement(assetIdA, 50),
                    AssetRequirement(assetIdB, 50),
                )

            assertFailsWith<TooManyInputsException> {
                coinSelector.select(
                    availableCoins = listOf(coinA, coinB),
                    targetAmount = 1000L,
                    assetRequirements = requirements,
                    dustThreshold = DUST_THRESHOLD,
                    currentSubDustOutputs = 0,
                    maxInputsWeightUnits = coinWu,
                )
            }
        }
    }

    @Test
    fun should_find_budget_feasible_asset_subset_when_differing_weights_and_amounts_exist() {
        runTest {
            val assetId = AssetId.create(sha256(secureRandom()), 0)

            val coin1 = createCoinWithAssets(2000, listOf(Asset(assetId.toString(), 1.toBigDecimal())))
            val coin2 = createCoinWithAssets(2000, listOf(Asset(assetId.toString(), 25.toBigDecimal())))
            val coin3 = createCoinWithAssets(2000, listOf(Asset(assetId.toString(), 25.toBigDecimal())))
            val coin4 =
                createCoinWithAssets(2000, listOf(Asset(assetId.toString(), 49.toBigDecimal())))
                    .copy(spendingConditionWitness = fr.acinq.bitcoin.ScriptWitness(listOf(ByteVector.fromHex("01".repeat(150)))))

            val coinWu = ArkTxWeightEstimator.getInputWeightUnits(coin1)
            val requirements = listOf(AssetRequirement(assetId, 50))

            val selectedCoins =
                coinSelector.select(
                    availableCoins = listOf(coin1, coin2, coin3, coin4),
                    targetAmount = 4000L,
                    assetRequirements = requirements,
                    dustThreshold = DUST_THRESHOLD,
                    currentSubDustOutputs = 0,
                    maxInputsWeightUnits = 2 * coinWu,
                )

            assertEquals(2, selectedCoins.size)
            assertTrue(selectedCoins.contains(coin2))
            assertTrue(selectedCoins.contains(coin3))
            assertEquals(4000L, selectedCoins.sumOf { it.txOut.amount.sat })
        }
    }

    @Test
    fun should_handle_incomplete_pair_and_triple_groups_without_out_of_bounds() {
        runTest {
            val coins = listOf(createCoin(600L), createCoin(600L))
            val targetAmount = 700L
            val dustAmount = 546L

            val selectedCoins =
                coinSelector.select(
                    availableCoins = coins,
                    targetAmount = targetAmount,
                    dustThreshold = dustAmount,
                    currentSubDustOutputs = 0,
                    maxOpReturnOutputs = 1,
                )

            assertEquals(2, selectedCoins.size)
            assertEquals(1200L, selectedCoins.sumOf { it.txOut.amount.sat })
        }
    }

    @Test
    fun should_not_return_exact_match_coin_in_tryFindBetterSelection_when_it_exceeds_weight_budget() {
        runTest {
            val heavyExactCoin =
                createCoin(5000L)
                    .copy(spendingConditionWitness = fr.acinq.bitcoin.ScriptWitness(listOf(ByteVector.fromHex("01".repeat(150)))))
            val coinWu = ArkTxWeightEstimator.getInputWeightUnits(heavyExactCoin)

            assertFailsWith<TooManyInputsException> {
                coinSelector.select(
                    availableCoins = listOf(heavyExactCoin),
                    targetAmount = 5000L,
                    dustThreshold = DUST_THRESHOLD,
                    currentSubDustOutputs = 0,
                    maxInputsWeightUnits = coinWu - 1,
                )
            }
        }
    }

    @Test
    fun should_credit_assets_already_present_in_selected_coins() {
        runTest {
            val assetIdA = AssetId.create(sha256(secureRandom()), 0)
            val assetIdB = AssetId.create(sha256(secureRandom()), 1)

            val coins =
                listOf(
                    createCoinWithAssets(
                        2000,
                        listOf(
                            Asset(assetIdA.toString(), 100.toBigDecimal()),
                            Asset(assetIdB.toString(), 100.toBigDecimal()),
                        ),
                    ),
                )

            val requirements =
                listOf(
                    AssetRequirement(assetIdA, 50),
                    AssetRequirement(assetIdB, 50),
                )

            val selectedCoins =
                coinSelector.select(
                    availableCoins = coins,
                    targetAmount = 2000L,
                    assetRequirements = requirements,
                    dustThreshold = DUST_THRESHOLD,
                    currentSubDustOutputs = 0,
                )

            assertEquals(1, selectedCoins.size)
        }
    }

    @Test
    fun should_resolve_sub_dust_change_by_funding_additional_btc_coins_for_asset_selection() {
        runTest {
            val assetId = AssetId.create(sha256(secureRandom()), 0)
            val assetCoin = createCoinWithAssets(5000, listOf(Asset(assetId.toString(), 100.toBigDecimal())))
            val btcCoin = createCoin(3000)

            val coins = listOf(assetCoin, btcCoin)
            val requirements = listOf(AssetRequirement(assetId, 50))
            val targetAmount = 4800L
            val dustThreshold = 546L

            val selectedCoins =
                coinSelector.select(
                    availableCoins = coins,
                    targetAmount = targetAmount,
                    assetRequirements = requirements,
                    dustThreshold = dustThreshold,
                    currentSubDustOutputs = 0,
                    maxOpReturnOutputs = 0,
                )

            assertEquals(2, selectedCoins.size)
            val totalAmount = selectedCoins.sumOf { it.txOut.amount.sat }
            val change = totalAmount - targetAmount
            assertTrue(change >= dustThreshold)
        }
    }

    private fun createCoin(amount: Long): ArkCoin {
        val contract = makeContract() as ArkPaymentContract
        val outpoint = OutPoint(TxId(sha256(secureRandom())), 0)
        val txOut = TxOut(amount.toSatoshi(), ByteVector.fromHex(contract.getScriptPubKey(Network.REGTEST)))

        return ArkCoin(
            contract.walletId,
            contract,
            getTimeMillis(),
            getTimeMillis() + 150000,
            975700,
            outpoint,
            txOut,
            contract.collaborativePath(),
            isSwept = false,
            isUnrolled = false,
        )
    }

    private fun createCoinWithAssets(
        amount: Long,
        assets: List<Asset>,
    ): ArkCoin {
        val contract = makeContract() as ArkPaymentContract
        val outpoint = OutPoint(TxId(sha256(secureRandom())), 0)
        val txOut = TxOut(amount.toSatoshi(), ByteVector.fromHex(contract.getScriptPubKey(Network.REGTEST)))

        return ArkCoin(
            contract.walletId,
            contract,
            getTimeMillis(),
            getTimeMillis() + 150000,
            975700,
            outpoint,
            txOut,
            contract.collaborativePath(),
            isSwept = false,
            isUnrolled = false,
            assets = assets,
        )
    }

    private fun makeContract(): ArkContract =
        ArkPaymentContract(
            "test-wallet",
            serverPubKey.toXOnlyPubKey().taprootDescriptor(),
            userPubKey.toXOnlyPubKey().taprootDescriptor(),
            144,
        )

    companion object {
        private const val DUST_THRESHOLD = 546L
        private const val COIN_WU = 430
    }
}
