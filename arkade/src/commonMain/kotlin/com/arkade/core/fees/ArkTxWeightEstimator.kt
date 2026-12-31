package com.arkade.core.fees

import com.arkade.core.bitcoin.compactSizeLength
import com.arkade.core.coins.ArkCoin
import fr.acinq.bitcoin.OP_CHECKSIG
import fr.acinq.bitcoin.OP_CHECKSIGVERIFY
import fr.acinq.bitcoin.Script
import fr.acinq.bitcoin.ScriptWitness

object ArkTxWeightEstimator {
    const val INPUT_NON_WITNESS_WU = 41 * 4

    fun getInputWeightUnits(coin: ArkCoin): Int {
        val scriptSize = coin.spendingScriptPath.script.size
        val controlBlockSize = coin.spendingScriptPath.control.size
        val signatureCount = coin.getNumberOfRequiredSignatures()

        var witnessWu =
            signatureCount.compactSizeLength() + signatureCount * (1 + 64) +
                scriptSize.compactSizeLength() + scriptSize +
                controlBlockSize.compactSizeLength() + controlBlockSize

        if (coin.spendingConditionWitness != null) {
            witnessWu += coin.spendingConditionWitness.weight() - 1
        }

        return INPUT_NON_WITNESS_WU + witnessWu
    }

    private fun ScriptWitness.weight(): Int {
        if (isNull()) return 0
        val bytes =
            stack.fold(stack.size.compactSizeLength()) { bytes, item ->
                bytes + item.size().compactSizeLength() + item.size()
            }
        // 1 WU per byte
        return bytes * 1
    }

    private fun ArkCoin.getNumberOfRequiredSignatures(): Int =
        Script.parse(spendingScriptPath.script).count { opcode ->
            opcode == OP_CHECKSIG || opcode == OP_CHECKSIGVERIFY
        }
}
