package com.arkade.core.services

import com.arkade.core.ArkTxOut
import com.arkade.core.assets.ExtensionPacket
import com.arkade.core.coins.ArkCoin

interface SpendingService {
    suspend fun spend(
        walletId: String,
        inputs: List<ArkCoin>,
        outputs: List<ArkTxOut>,
        extensionPackets: List<ExtensionPacket>,
    )

    suspend fun spend(
        walletId: String,
        outputs: List<ArkTxOut>,
        extensionPackets: List<ExtensionPacket>,
    )

    suspend fun getAvailableCoins(): List<ArkCoin>
}
