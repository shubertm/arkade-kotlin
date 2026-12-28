package com.arkade.core.fees

import com.arkade.core.bitcoin.compactSizeLength
import com.arkade.core.coins.ArkCoin
import fr.acinq.bitcoin.OP_CHECKSIG
import fr.acinq.bitcoin.OP_CHECKSIGVERIFY
import fr.acinq.bitcoin.Script

object ArkTxWeightEstimator {
    const val INPUT_NON_WITNESS_WU = 41 * 4

    fun getInputWeightUnits(coin: ArkCoin): Int {
        val scriptSize = coin.spendingScriptPath.script.size
        val controlBlockSize = coin.spendingScriptPath.control.size
        val signatureCount = coin.getNumberOfRequiredSignatures()

        val additionalWitnessItemsCount = coin.spendingConditionWitness?.stack?.size ?: 0
        val totalWitnessItems = signatureCount + additionalWitnessItemsCount + 2

        var witnessWu =
            totalWitnessItems.compactSizeLength() +
                signatureCount * (1 + 64) +
                scriptSize.compactSizeLength() + scriptSize +
                controlBlockSize.compactSizeLength() + controlBlockSize

        if (coin.spendingConditionWitness != null) {
            witnessWu +=
                coin.spendingConditionWitness.stack.sumOf { item ->
                    item.size().compactSizeLength() + item.size()
                }
        }

        return INPUT_NON_WITNESS_WU + witnessWu
    }

    private fun ArkCoin.getNumberOfRequiredSignatures(): Int =
        Script.parse(spendingScriptPath.script).count { opcode ->
            opcode == OP_CHECKSIG || opcode == OP_CHECKSIGVERIFY
        }
}
