package com.arkade.core.coins

import com.arkade.core.assets.Asset
import com.arkade.core.assets.AssetId
import com.arkade.core.assets.AssetRequirement
import com.arkade.core.bitcoin.Network
import com.arkade.core.contracts.ArkContract
import com.arkade.core.contracts.ArkPaymentContract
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
}
