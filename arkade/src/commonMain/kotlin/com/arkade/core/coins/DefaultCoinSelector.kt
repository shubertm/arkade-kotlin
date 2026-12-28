package com.arkade.core.coins

import com.arkade.core.assets.AssetRequirement
import com.arkade.core.fees.ArkTxWeightEstimator

class DefaultCoinSelector : CoinSelector {
    override suspend fun select(
        availableCoins: List<ArkCoin>,
        targetAmount: Long,
        dustThreshold: Long,
        currentSubDustOutputs: Int,
        maxOpReturnOutputs: Int,
        maxInputsWeightUnits: Int?,
    ): List<ArkCoin> {
        val availableCoins = availableCoins.filterNot { coin -> coin.isUnrolled }

        if (availableCoins.isEmpty()) throw Exception("Not enough funds to create transaction: $targetAmount")

        val totalAvailableAmount = availableCoins.sumOf { coin -> coin.txOut.amount.sat }

        if (totalAvailableAmount < targetAmount) {
            throw Exception("Not enough funds to create transaction: $targetAmount")
        }

        var currentTotalAmount = 0L
        var usedWu = 0

        val canAddSubDustChange = currentSubDustOutputs + 1 <= maxOpReturnOutputs

        val selectedCoins =
            buildList {
                availableCoins.forEach { coin ->

                    val coinWu = ArkTxWeightEstimator.getInputWeightUnits(coin)

                    if (coin.txOut.amount.sat >= targetAmount) {
                        clear()
                        add(coin)
                        currentTotalAmount = coin.txOut.amount.sat
                        usedWu = coinWu

                        if (currentTotalAmount > targetAmount || (maxInputsWeightUnits != null && coinWu > maxInputsWeightUnits)) {
                            return@forEach
                        } else {
                            return@buildList
                        }
                    }

                    if (currentTotalAmount >= targetAmount) {
                        val change = currentTotalAmount - targetAmount
                        if (change == 0L || change >= dustThreshold || canAddSubDustChange) {
                            return@forEach
                        }
                    }

                    if (maxInputsWeightUnits != null && usedWu + coinWu > maxInputsWeightUnits && currentTotalAmount >= targetAmount) {
                        return@forEach
                    }

                    add(coin)
                    currentTotalAmount += coin.txOut.amount.sat
                    usedWu += coinWu
                }
            }

        val finalChange = currentTotalAmount - targetAmount

        if (finalChange in 1..<dustThreshold && !canAddSubDustChange) {
            val remainingCoins = availableCoins.filterNot { coin -> selectedCoins.contains(coin) }

            remainingCoins.forEach { coin ->
                val extraWu = ArkTxWeightEstimator.getInputWeightUnits(coin)
                if (maxInputsWeightUnits != null && (usedWu + extraWu) > maxInputsWeightUnits) {
                    return@forEach
                }

                val newChange = finalChange + coin.txOut.amount.sat
                if (newChange >= dustThreshold) {
                    val selectedCoins = selectedCoins + coin
                    return selectedCoins
                }
            }

            val betterSelection = tryFindBetterSelection(availableCoins, targetAmount, dustThreshold, maxInputsWeightUnits)

            if (betterSelection != null) return betterSelection

            if (maxInputsWeightUnits != null) {
                return selectByMaxWeight(availableCoins, targetAmount, maxInputsWeightUnits, dustThreshold, canAddSubDustChange)
            }

            val fallbackChange = availableCoins.sumOf { coin -> coin.txOut.amount.sat } - targetAmount
            if (fallbackChange in 1..<dustThreshold) {
                throw Exception("Not enough funds to create transaction: $targetAmount")
            }

            return availableCoins
        }

        if (maxInputsWeightUnits != null && usedWu > maxInputsWeightUnits) {
            return selectByMaxWeight(availableCoins, targetAmount, maxInputsWeightUnits, dustThreshold, canAddSubDustChange)
        }

        return selectedCoins
    }

    override suspend fun select(
        availableCoins: List<ArkCoin>,
        targetAmount: Long,
        assetRequirements: List<AssetRequirement>,
        dustThreshold: Long,
        currentSubDustOutputs: Int,
        maxOpReturnOutputs: Int,
        maxInputsWeightUnits: Int?,
    ): List<ArkCoin> {
        val availableCoins = availableCoins.filterNot { coin -> coin.isUnrolled }

        if (assetRequirements.isEmpty()) {
            return select(availableCoins, targetAmount, dustThreshold, currentSubDustOutputs, maxOpReturnOutputs, maxInputsWeightUnits)
        }

        var btcFromAssetCoins = 0L
        var usedWu = 0

        val selectedCoins =
            buildList {
                assetRequirements.forEach { assetReq ->
                    val assetCoins =
                        availableCoins
                            .filter { coin ->
                                !this.contains(coin) &&
                                    !coin.assets.isNullOrEmpty() &&
                                    coin.assets.any { coinAsset -> coinAsset.id == assetReq.assetId.toString() }
                            }.sortedBy { coin ->
                                coin.assets?.first { coinAsset -> coinAsset.id == assetReq.assetId.toString() }?.amount
                            }

                    var assetTotal = 0L
                    var budgetExhausted = false

                    run checkAssetCoins@{
                        assetCoins.forEach { coin ->
                            val assetAmount =
                                coin.assets
                                    ?.find { asset ->
                                        asset.id == assetReq.assetId.toString() && asset.amount >= assetReq.amount
                                    }?.amount
                                    ?.longValue()
                                    ?: coin.assets
                                        ?.find { asset -> asset.id == assetReq.assetId.toString() }
                                        ?.amount
                                        ?.longValue()

                            val coinWu = ArkTxWeightEstimator.getInputWeightUnits(coin)

                            if (assetAmount != null && assetAmount >= assetReq.amount) {
                                if (maxInputsWeightUnits != null && coinWu > maxInputsWeightUnits) {
                                    budgetExhausted = true
                                    return@forEach
                                }
                                removeAll { removedCoin ->
                                    removedCoin.assets?.map { asset -> asset.id }?.contains(assetReq.assetId.toString()) == true
                                }
                                add(coin)
                                assetTotal = assetAmount
                                btcFromAssetCoins = coin.txOut.amount.sat
                                usedWu = coinWu
                                return@checkAssetCoins
                            }

                            if (assetTotal >= assetReq.amount) return@forEach

                            if (maxInputsWeightUnits != null && usedWu + coinWu > maxInputsWeightUnits) {
                                budgetExhausted = true
                                return@forEach
                            }

                            add(coin)
                            btcFromAssetCoins += coin.txOut.amount.sat
                            usedWu += coinWu
                            assetTotal += assetAmount ?: 0L
                        }
                    }

                    if (assetTotal < assetReq.amount) {
                        val totalAvailableAsset =
                            availableCoins.sumOf { coin ->
                                coin.assets
                                    ?.filter { asset -> asset.id == assetReq.assetId.toString() }
                                    ?.sumOf { asset -> asset.amount.longValue() }
                                    ?: 0L
                            }

                        if (maxInputsWeightUnits != null && (budgetExhausted || totalAvailableAsset >= assetReq.amount)) {
                            throw TooManyInputsException(maxInputsWeightUnits)
                        }

                        throw Exception("Not enough ${assetReq.assetId} funds: have $assetTotal, need ${assetReq.amount}")
                    }
                }
            }

        val remainingBtc = targetAmount - btcFromAssetCoins
        val change = btcFromAssetCoins - targetAmount

        if (maxInputsWeightUnits != null && usedWu > maxInputsWeightUnits) {
            throw TooManyInputsException(maxInputsWeightUnits)
        }

        if (remainingBtc <= 0 && (change == 0L || change >= dustThreshold)) return selectedCoins

        val remainingCoins = availableCoins.filterNot { coin -> selectedCoins.contains(coin) }

        if (remainingCoins.isEmpty() || remainingCoins.sumOf { coin -> coin.txOut.amount.sat } < remainingBtc) {
            if (selectedCoins.sumOf { coin -> coin.txOut.amount.sat } >= targetAmount) {
                return selectedCoins
            }

            throw Exception("Not enough BTC funds to create transaction")
        }

        val remainingBudget = if (maxInputsWeightUnits != null) maxInputsWeightUnits - usedWu else null

        val selectedRemainingCoins =
            select(
                remainingCoins,
                remainingBtc,
                dustThreshold,
                currentSubDustOutputs,
                maxOpReturnOutputs,
                remainingBudget,
            )

        return selectedCoins + selectedRemainingCoins
    }

    private fun tryFindBetterSelection(
        availableCoins: List<ArkCoin>,
        targetAmount: Long,
        dustThreshold: Long,
        maxInputsWeightUnits: Int? = null,
    ): List<ArkCoin>? {
        availableCoins.forEach { coin ->
            if (coin.txOut.amount.sat == targetAmount) return listOf(coin)
        }

        for (coinIndex in availableCoins.indices step 2) {
            val coin1 = availableCoins[coinIndex]

            val nextCoinIndex = coinIndex + 1
            val lastIndex = availableCoins.lastIndex
            if (nextCoinIndex > lastIndex) break

            val coin2 = availableCoins[coinIndex + 1]

            val totalWeight = ArkTxWeightEstimator.getInputWeightUnits(coin1) + ArkTxWeightEstimator.getInputWeightUnits(coin2)
            if (maxInputsWeightUnits != null && totalWeight > maxInputsWeightUnits) {
                return null
            }

            val totalAmount = coin1.txOut.amount.sat + coin2.txOut.amount.sat
            val change = totalAmount - targetAmount
            if (change == 0L || change >= dustThreshold) return listOf(coin1, coin2)
        }

        for (coinIndex in availableCoins.indices step 3) {
            if (coinIndex >= 10) break
            val coin1 = availableCoins[coinIndex]

            val lastIndex = availableCoins.lastIndex

            val nextCoinIndex = coinIndex + 1
            if (nextCoinIndex > lastIndex) break
            val coin2 = availableCoins[nextCoinIndex]

            val thirdCoinIndex = nextCoinIndex + 1
            if (thirdCoinIndex > lastIndex) break
            val coin3 = availableCoins[thirdCoinIndex]

            val totalWeight =
                ArkTxWeightEstimator.getInputWeightUnits(coin1) + ArkTxWeightEstimator.getInputWeightUnits(coin2) +
                    ArkTxWeightEstimator.getInputWeightUnits(coin3)
            if (maxInputsWeightUnits != null && totalWeight > maxInputsWeightUnits) {
                return null
            }

            val totalAmount = coin1.txOut.amount.sat + coin2.txOut.amount.sat + coin3.txOut.amount.sat
            val change = totalAmount - targetAmount
            if (change == 0L || change >= dustThreshold) return listOf(coin1, coin2, coin3)
        }

        return null
    }

    private fun selectByMaxWeight(
        availableCoins: List<ArkCoin>,
        targetAmount: Long,
        maxInputsWeightUnits: Int,
        dustThreshold: Long = 0L,
        canAddSubDustChange: Boolean = true,
    ): List<ArkCoin> {
        var cappedWu = 0L
        val cappedCoins =
            buildList {
                availableCoins.sortedByDescending { coin -> coin.txOut.amount.sat }.forEach { coin ->
                    val wu = ArkTxWeightEstimator.getInputWeightUnits(coin)
                    if (cappedWu + wu > maxInputsWeightUnits) return@forEach
                    add(coin)
                    cappedWu += wu
                }
            }

        val selectedAmount = cappedCoins.sumOf { coin -> coin.txOut.amount.sat }
        if (selectedAmount < targetAmount) {
            throw TooManyInputsException(maxInputsWeightUnits)
        }

        val change = selectedAmount - targetAmount
        if (change in 1..<dustThreshold && !canAddSubDustChange) {
            throw Exception("Not enough funds to create transaction: $targetAmount")
        }

        return cappedCoins
    }
}
