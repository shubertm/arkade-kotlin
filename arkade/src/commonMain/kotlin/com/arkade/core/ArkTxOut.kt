package com.arkade.core

import com.arkade.core.assets.ArkTxOutAsset
import fr.acinq.bitcoin.Satoshi
import fr.acinq.bitcoin.TxOut
import fr.acinq.bitcoin.byteVector

data class ArkTxOut(
    val type: Type,
    private val amount: Satoshi,
    private val destination: ArkAddress,
) {
    val output = TxOut(amount, destination.toP2TRScriptPubkey().byteVector())

    private val assets = mutableListOf<ArkTxOutAsset>()

    fun addAsset(asset: ArkTxOutAsset) {
        assets.add(asset)
    }

    fun <T : Iterable<ArkTxOutAsset>> addAssets(assets: T) {
        this.assets.addAll(assets)
    }

    fun getAssets(): List<ArkTxOutAsset> = assets

    enum class Type {
        VTXO,
        ON_CHAIN,
    }
}
