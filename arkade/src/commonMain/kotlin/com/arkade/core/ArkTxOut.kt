package com.arkade.core

import com.arkade.core.assets.ArkTxOutAsset
import fr.acinq.bitcoin.ByteVector
import fr.acinq.bitcoin.Satoshi
import fr.acinq.bitcoin.TxOut

data class ArkTxOut(
    val type: Type,
    private val amount: Satoshi,
    private val scriptPubKey: ByteVector,
) {
    val output = TxOut(amount, scriptPubKey)

    private val assets = mutableListOf<ArkTxOutAsset>()

    fun addAsset(asset: ArkTxOutAsset) {
        assets.add(asset)
    }

    fun <T : Iterable<ArkTxOutAsset>> addAssets(assets: T) {
        this.assets.addAll(assets)
    }

    enum class Type {
        VTXO,
        ON_CHAIN,
    }
}
