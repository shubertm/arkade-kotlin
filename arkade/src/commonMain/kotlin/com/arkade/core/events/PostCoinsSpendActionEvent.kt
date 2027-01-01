package com.arkade.core.events

import com.arkade.core.coins.ArkCoin
import fr.acinq.bitcoin.TxId
import fr.acinq.bitcoin.psbt.Psbt

data class PostCoinsSpendActionEvent(
    val inputs: List<ArkCoin>,
    val actionState: ActionState,
    val txId: TxId? = null,
    val tx: Psbt? = null,
    val failReason: String? = null,
)
