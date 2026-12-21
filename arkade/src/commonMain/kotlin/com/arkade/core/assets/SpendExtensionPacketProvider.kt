package com.arkade.core.assets

import com.arkade.core.coins.ArkCoin

interface SpendExtensionPacketProvider {
    fun buildPackets(inputs: List<ArkCoin>): List<ExtensionPacket>
}
