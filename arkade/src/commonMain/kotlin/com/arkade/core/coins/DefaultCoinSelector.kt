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

        if (maxInputsWeightUnits != null && (usedWu > maxInputsWeightUnits || currentTotalAmount < targetAmount)) {
            return selectByMaxWeight(availableCoins, targetAmount, maxInputsWeightUnits, dustThreshold, canAddSubDustChange)
        }

        if (currentTotalAmount < targetAmount) {
            throw Exception("Not enough funds to create transaction: $targetAmount")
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
                    val alreadySelectedAssetTotal =
                        this.sumOf { coin: ArkCoin ->
                            coin.assets
                                ?.find { asset -> asset.id == assetReq.assetId.toString() }
                                ?.amount
                                ?.longValue()
                                ?: 0L
                        }

                    if (alreadySelectedAssetTotal >= assetReq.amount) {
                        return@forEach
                    }

                    val remainingAssetNeeded = assetReq.amount - alreadySelectedAssetTotal

                    val availableCandidateCoins =
                        availableCoins.filterNot { coin -> this.contains(coin) }

                    val assetCoinsAscending =
                        availableCandidateCoins
                            .filter { coin ->
                                !coin.assets.isNullOrEmpty() &&
                                    coin.assets.any { coinAsset -> coinAsset.id == assetReq.assetId.toString() }
                            }.sortedBy { coin ->
                                coin.assets
                                    ?.filter { asset -> asset.id == assetReq.assetId.toString() }
                                    ?.sumOf { asset -> asset.amount.longValue() }
                            }

                    val assetCoinsDescending =
                        assetCoinsAscending.sortedByDescending { coin ->
                            coin.assets
                                ?.filter { asset -> asset.id == assetReq.assetId.toString() }
                                ?.sumOf { asset -> asset.amount.longValue() }
                        }

                    var bestAssetTotal = alreadySelectedAssetTotal
                    var bestBtcFromAsset = 0L
                    var bestUsedWu = 0
                    var selectedForAsset: List<ArkCoin>? = null
                    var budgetExhausted = false

                    val candidateOrderings =
                        if (maxInputsWeightUnits != null) {
                            listOf(assetCoinsAscending, assetCoinsDescending)
                        } else {
                            listOf(assetCoinsAscending)
                        }

                    for (candidateAssetCoins in candidateOrderings) {
                        var assetTotal = alreadySelectedAssetTotal
                        var btcFromAsset = 0L
                        var candidateUsedWu = 0
                        val candidateCoins = mutableListOf<ArkCoin>()

                        run checkAssetCoins@{
                            candidateAssetCoins.forEach { coin ->
                                val assetAmount =
                                    coin.assets
                                        ?.filter { asset -> asset.id == assetReq.assetId.toString() }
                                        ?.sumOf { asset -> asset.amount.longValue() }
                                        ?: 0L

                                val coinWu = ArkTxWeightEstimator.getInputWeightUnits(coin)

                                if (assetAmount >= remainingAssetNeeded) {
                                    if (maxInputsWeightUnits != null && (usedWu + coinWu) > maxInputsWeightUnits) {
                                        budgetExhausted = true
                                        return@forEach
                                    }
                                    candidateCoins.removeAll { removedCoin ->
                                        removedCoin.assets?.map { asset -> asset.id }?.contains(assetReq.assetId.toString()) == true
                                    }
                                    candidateCoins.add(coin)
                                    assetTotal = alreadySelectedAssetTotal +
                                        candidateCoins.sumOf { c ->
                                            c.assets
                                                ?.filter { asset ->
                                                    asset.id == assetReq.assetId.toString()
                                                }?.sumOf { asset -> asset.amount.longValue() }
                                                ?: 0L
                                        }
                                    btcFromAsset = candidateCoins.sumOf { it.txOut.amount.sat }
                                    candidateUsedWu = candidateCoins.sumOf { ArkTxWeightEstimator.getInputWeightUnits(it) }
                                    return@checkAssetCoins
                                }

                                if (assetTotal >= assetReq.amount) return@forEach

                                if (maxInputsWeightUnits != null && usedWu + candidateUsedWu + coinWu > maxInputsWeightUnits) {
                                    budgetExhausted = true
                                    return@forEach
                                }

                                candidateCoins.add(coin)
                                btcFromAsset += coin.txOut.amount.sat
                                candidateUsedWu += coinWu
                                assetTotal += assetAmount
                            }
                        }

                        if (assetTotal >= assetReq.amount) {
                            selectedForAsset = candidateCoins
                            bestAssetTotal = assetTotal
                            bestBtcFromAsset = btcFromAsset
                            bestUsedWu = candidateUsedWu
                            break
                        } else {
                            if (assetTotal > bestAssetTotal) {
                                bestAssetTotal = assetTotal
                            }
                        }
                    }

                    if (selectedForAsset == null && maxInputsWeightUnits != null) {
                        val availableWeightBudget = maxInputsWeightUnits - usedWu
                        val subsetMatch: List<ArkCoin>? =
                            findBudgetFeasibleAssetSubset(
                                availableCandidateCoins,
                                assetReq.assetId.toString(),
                                remainingAssetNeeded,
                                availableWeightBudget,
                            )
                        if (subsetMatch != null) {
                            selectedForAsset = subsetMatch
                            bestAssetTotal = alreadySelectedAssetTotal +
                                subsetMatch.sumOf { coin: ArkCoin ->
                                    coin.assets
                                        ?.filter { asset ->
                                            asset.id == assetReq.assetId.toString()
                                        }?.sumOf { asset -> asset.amount.longValue() }
                                        ?: 0L
                                }
                            bestBtcFromAsset = subsetMatch.sumOf { coin: ArkCoin -> coin.txOut.amount.sat }
                            bestUsedWu = subsetMatch.sumOf { coin: ArkCoin -> ArkTxWeightEstimator.getInputWeightUnits(coin) }
                        }
                    }

                    if (selectedForAsset != null) {
                        addAll(selectedForAsset)
                        btcFromAssetCoins += bestBtcFromAsset
                        usedWu += bestUsedWu
                    } else {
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

                        throw Exception("Not enough ${assetReq.assetId} funds: have $bestAssetTotal, need ${assetReq.amount}")
                    }
                }
            }

        val remainingBtc = targetAmount - btcFromAssetCoins
        val change = btcFromAssetCoins - targetAmount
        val canAddSubDustChange = currentSubDustOutputs + 1 <= maxOpReturnOutputs

        if (maxInputsWeightUnits != null && usedWu > maxInputsWeightUnits) {
            throw TooManyInputsException(maxInputsWeightUnits)
        }

        if (remainingBtc <= 0 && (change == 0L || change >= dustThreshold || canAddSubDustChange)) return selectedCoins

        val neededBtc = if (remainingBtc > 0) remainingBtc else dustThreshold - change

        val remainingCoins = availableCoins.filterNot { coin -> selectedCoins.contains(coin) }

        if (remainingCoins.isEmpty() || remainingCoins.sumOf { coin -> coin.txOut.amount.sat } < neededBtc) {
            if (selectedCoins.sumOf { coin -> coin.txOut.amount.sat } >= targetAmount) {
                val assetChange = selectedCoins.sumOf { coin -> coin.txOut.amount.sat } - targetAmount
                if (assetChange == 0L || assetChange >= dustThreshold || canAddSubDustChange) {
                    return selectedCoins
                }
            }

            throw Exception("Not enough BTC funds to create transaction")
        }

        val remainingBudget = if (maxInputsWeightUnits != null) maxInputsWeightUnits - usedWu else null

        val selectedRemainingCoins =
            select(
                remainingCoins,
                neededBtc,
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
            if (coin.txOut.amount.sat == targetAmount) {
                if (maxInputsWeightUnits == null || ArkTxWeightEstimator.getInputWeightUnits(coin) <= maxInputsWeightUnits) {
                    return listOf(coin)
                }
            }
        }

        for (i in 0..availableCoins.size - 2 step 2) {
            val coin1 = availableCoins[i]
            val coin2 = availableCoins[i + 1]

            val totalWeight = ArkTxWeightEstimator.getInputWeightUnits(coin1) + ArkTxWeightEstimator.getInputWeightUnits(coin2)
            if (maxInputsWeightUnits != null && totalWeight > maxInputsWeightUnits) {
                continue
            }

            val totalAmount = coin1.txOut.amount.sat + coin2.txOut.amount.sat
            val change = totalAmount - targetAmount
            if (change == 0L || change >= dustThreshold) return listOf(coin1, coin2)
        }

        for (i in 0..availableCoins.size - 3 step 3) {
            if (i >= 9) break
            val coin1 = availableCoins[i]
            val coin2 = availableCoins[i + 1]
            val coin3 = availableCoins[i + 2]

            val totalWeight =
                ArkTxWeightEstimator.getInputWeightUnits(coin1) +
                    ArkTxWeightEstimator.getInputWeightUnits(coin2) +
                    ArkTxWeightEstimator.getInputWeightUnits(coin3)
            if (maxInputsWeightUnits != null && totalWeight > maxInputsWeightUnits) {
                continue
            }

            val totalAmount = coin1.txOut.amount.sat + coin2.txOut.amount.sat + coin3.txOut.amount.sat
            val change = totalAmount - targetAmount
            if (change == 0L || change >= dustThreshold) return listOf(coin1, coin2, coin3)
        }

        return null
    }

    private fun findBudgetFeasibleAssetSubset(
        candidateCoins: List<ArkCoin>,
        assetId: String,
        remainingAssetNeeded: Long,
        availableWeightBudget: Int,
    ): List<ArkCoin>? {
        val coinInfos =
            candidateCoins.mapNotNull { coin ->
                val amount =
                    coin.assets
                        ?.filter { asset -> asset.id == assetId }
                        ?.sumOf { asset -> asset.amount.longValue() }
                        ?: 0L
                if (amount > 0) Triple(coin, amount, ArkTxWeightEstimator.getInputWeightUnits(coin)) else null
            }

        if (coinInfos.isEmpty()) return null

        val singleMatch =
            coinInfos
                .filter { it.second >= remainingAssetNeeded && it.third <= availableWeightBudget }
                .minByOrNull { it.third }
        if (singleMatch != null) {
            return listOf(singleMatch.first)
        }

        var bestSubset: List<ArkCoin>? = null
        var minWeight = Int.MAX_VALUE

        fun search(
            index: Int,
            currentSubset: MutableList<Triple<ArkCoin, Long, Int>>,
            currentAssetTotal: Long,
            currentWeightTotal: Int,
        ) {
            if (currentAssetTotal >= remainingAssetNeeded) {
                if (currentWeightTotal < minWeight) {
                    minWeight = currentWeightTotal
                    bestSubset = currentSubset.map { it.first }
                }
                return
            }

            if (index >= coinInfos.size || currentWeightTotal >= minWeight) {
                return
            }

            val next = coinInfos[index]

            if (currentWeightTotal + next.third <= availableWeightBudget) {
                currentSubset.add(next)
                search(index + 1, currentSubset, currentAssetTotal + next.second, currentWeightTotal + next.third)
                currentSubset.removeAt(currentSubset.lastIndex)
            }

            search(index + 1, currentSubset, currentAssetTotal, currentWeightTotal)
        }

        search(0, mutableListOf(), 0L, 0)
        return bestSubset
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
