package com.arkade.core.fees

import com.arkade.core.coins.ArkCoin

object ArkTxWeightEstimator {
    const val INPUT_NON_WITNESS_WU = 41 * 4

    fun getInputWeightUnits(coin: ArkCoin): Int = INPUT_NON_WITNESS_WU + coin.txOut.weight()
}
