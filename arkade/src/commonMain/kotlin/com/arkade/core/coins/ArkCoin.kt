package com.arkade.core.coins

import com.arkade.core.assets.Asset
import com.arkade.core.contracts.ArkContract
import com.arkade.core.vtxos.ScriptSpendingPath
import fr.acinq.bitcoin.OP_CHECKSEQUENCEVERIFY
import fr.acinq.bitcoin.OutPoint
import fr.acinq.bitcoin.Script
import fr.acinq.bitcoin.ScriptWitness
import fr.acinq.bitcoin.TxOut

data class ArkCoin(
    val walletId: String,
    val contract: ArkContract,
    val createdAt: Long,
    val expiresAt: Long,
    val expiresAtHeight: Long,
    val outpoint: OutPoint,
    val txOut: TxOut,
    val spendingScriptPath: ScriptSpendingPath,
    val isSwept: Boolean,
    val isUnrolled: Boolean,
    val spendingConditionWitness: ScriptWitness? = null,
    val lockTime: Long? = null,
    val sequence: Long? = null,
    val signerDescriptor: String? = null,
    val assets: List<Asset>? = null,
) {
    init {
        val script = Script.parse(spendingScriptPath.script)
        if (sequence == null && script.contains(OP_CHECKSEQUENCEVERIFY)) {
            throw IllegalArgumentException("Sequence is required")
        }
    }

    /**
     * Whether this coin must be spent by a forfeit transaction during batch finalization.
     *
     * This is the case for any coin that is neither being swept (`isSwept`) nor a boarding
     * coin being unrolled into the batch (`isUnrolled`).
     */
    fun requiresForfeit(): Boolean = !isSwept && !isUnrolled
}
