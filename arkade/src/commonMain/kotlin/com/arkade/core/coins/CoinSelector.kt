package com.arkade.core.coins

import com.arkade.core.assets.AssetRequirement

interface CoinSelector {
    suspend fun select(
        availableCoins: List<ArkCoin>,
        targetAmount: Long,
        dustThreshold: Long,
        currentSubDustOutputs: Int,
        maxOpReturnOutputs: Int = 1,
        maxInputsWeightUnits: Int? = null,
    ): List<ArkCoin>

    suspend fun select(
        availableCoins: List<ArkCoin>,
        targetAmount: Long,
        assetRequirements: List<AssetRequirement>,
        dustThreshold: Long,
        currentSubDustOutputs: Int,
        maxOpReturnOutputs: Int = 1,
        maxInputsWeightUnits: Int? = null,
    ): List<ArkCoin>
}
