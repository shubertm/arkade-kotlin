package com.arkade.core.services

import com.arkade.core.ArkTxOut
import com.arkade.core.assets.ExtensionPacket
import com.arkade.core.coins.ArkCoin
import fr.acinq.bitcoin.TxId

interface SpendingService {
    suspend fun spend(
        walletId: String,
        inputs: List<ArkCoin>,
        outputs: List<ArkTxOut>,
        extensionPackets: List<ExtensionPacket>,
    ): TxId

    suspend fun spend(
        walletId: String,
        outputs: List<ArkTxOut>,
        extensionPackets: List<ExtensionPacket>,
    ): TxId

    suspend fun getAvailableCoins(): List<ArkCoin>
}
