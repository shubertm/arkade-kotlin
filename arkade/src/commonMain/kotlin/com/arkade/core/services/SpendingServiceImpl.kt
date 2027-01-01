package com.arkade.core.services

import com.arkade.core.ArkAddress
import com.arkade.core.ArkServerInfo
import com.arkade.core.ArkTransactionBuilder
import com.arkade.core.ArkTxOut
import com.arkade.core.EventHandlingExtensions.safelyHandleEvent
import com.arkade.core.LockedVTXOException
import com.arkade.core.MAX_OP_RETURN_OUTPUTS
import com.arkade.core.assets.AssetPacketBuilder
import com.arkade.core.assets.Extension
import com.arkade.core.assets.ExtensionPacket
import com.arkade.core.assets.SpendExtensionPacketProvider
import com.arkade.core.coins.ArkCoin
import com.arkade.core.contracts.ArkContract
import com.arkade.core.contracts.ContractState
import com.arkade.core.events.ActionState
import com.arkade.core.events.EventHandler
import com.arkade.core.events.PostCoinsSpendActionEvent
import com.arkade.core.wallet.Wallet
import com.arkade.utils.Log
import com.arkade.utils.debug
import com.arkade.utils.success
import fr.acinq.bitcoin.TxId
import fr.acinq.bitcoin.TxOut
import fr.acinq.bitcoin.toSatoshi
import io.ktor.utils.io.CancellationException

class SpendingServiceImpl(
    private val wallet: Wallet,
    private val paymentService: ContractService,
    private val postSpendEventHandlers: Iterable<EventHandler<PostCoinsSpendActionEvent>>,
    private val extensionPacketProviders: Iterable<SpendExtensionPacketProvider>? = null,
) : SpendingService {
    override suspend fun spend(
        walletId: String,
        inputs: List<ArkCoin>,
        outputs: List<ArkTxOut>,
        extensionPackets: List<ExtensionPacket>,
    ): TxId {
        Log.debug(LOG_TAG, "Spending ${inputs.size} inputs with ${outputs.size} outputs for wallet $walletId")

        return runCatching {
            val serverInfo = wallet.serverInfo
            val maxOpReturnOutputs = serverInfo.getMaxOpReturnOutputs()

            val totalInputs = inputs.sumOf { it.txOut.amount.sat }

            val totalOutputs = outputs.sumOf { it.output.amount.sat }

            validateVtxoOutputBounds(serverInfo, outputs)

            val numberOfExplicitSubDustOutputs = outputs.count { it.output.amount.sat < serverInfo.dust }

            val change = totalInputs - totalOutputs

            var changeAddress: ArkAddress? = null

            var needsChange = change >= serverInfo.dust || (change > 0 && numberOfExplicitSubDustOutputs + 1 <= maxOpReturnOutputs)

            if (!needsChange && hasAssetChange(inputs, outputs)) {
                needsChange = true
            }

            if (needsChange) {
                val inputContracts = inputs.map { input -> input.contract }
                changeAddress =
                    paymentService
                        .derive(
                            ArkContract.Purpose.SEND_TO_SELF,
                            inputContracts,
                            ContractState.INACTIVE,
                        ).getArkAddress(serverInfo.network)
            }

            val outputs =
                buildList {
                    if (change >= serverInfo.dust) {
                        val changeOutput =
                            ArkTxOut(
                                ArkTxOut.Type.VTXO,
                                change.toSatoshi(),
                                changeAddress!!,
                            )
                        addAll(outputs)
                        add(changeOutput)
                    } else if (change > 0 && numberOfExplicitSubDustOutputs + 1 <= maxOpReturnOutputs) {
                        val changeOutput =
                            ArkTxOut(
                                ArkTxOut.Type.VTXO,
                                change.toSatoshi(),
                                changeAddress!!,
                            )
                        add(changeOutput)
                        addAll(outputs)
                    }
                }

            val extensionOutput = buildExtensionOut(inputs, outputs, extensionPackets)

            val tx = ArkTransactionBuilder.constructAndSubmitArkTx(inputs, outputs, extensionOutput)

            val txId = tx.global.tx.txid
            Log.success(LOG_TAG, "Spending transaction $txId completed successfully for wallet $walletId")

            val event = PostCoinsSpendActionEvent(inputs, ActionState.SUCCESSFUL, txId, tx, null)
            postSpendEventHandlers.safelyHandleEvent(event)

            txId
        }.onFailure {
            if (it is CancellationException || it is LockedVTXOException) throw it

            val event = PostCoinsSpendActionEvent(inputs, ActionState.FAILED)
            postSpendEventHandlers.safelyHandleEvent(event)

            throw it
        }.getOrThrow()
    }

    override suspend fun spend(
        walletId: String,
        outputs: List<ArkTxOut>,
        extensionPackets: List<ExtensionPacket>,
    ): TxId {
        TODO("Not yet implemented")
    }

    override suspend fun getAvailableCoins(): List<ArkCoin> {
        TODO("Not yet implemented")
    }

    private fun ArkServerInfo.getMaxOpReturnOutputs(): Int = if (maxOpReturnOutputs > 0) maxOpReturnOutputs else MAX_OP_RETURN_OUTPUTS

    private fun validateVtxoOutputBounds(
        serverInfo: ArkServerInfo,
        outputs: List<ArkTxOut>,
    ) {
        outputs.forEach { output ->
            if (output.type != ArkTxOut.Type.VTXO) return@forEach

            if (output.output.amount.sat < serverInfo.dust) return@forEach

            if (serverInfo.vtxoMinAmount > 0 && output.output.amount.sat < serverInfo.vtxoMinAmount) {
                throw UnsupportedOperationException(
                    "Output value ${output.output.amount.sat} is below the server minimum VTXO amount of ${serverInfo.vtxoMinAmount}",
                )
            }

            if (output.output.amount.sat > serverInfo.vtxoMaxAmount) {
                throw UnsupportedOperationException(
                    "Output value ${output.output.amount.sat} exceeds the server maximum VTXO amount of ${serverInfo.vtxoMaxAmount}",
                )
            }
        }
    }

    private fun hasAssetChange(
        inputs: List<ArkCoin>,
        outputs: List<ArkTxOut>,
    ): Boolean {
        val inputAssets =
            inputs
                .flatMap { input ->
                    if (input.assets.isNullOrEmpty()) return@flatMap emptyList()
                    input.assets
                }.groupBy { asset -> asset.id }
                .entries
                .associate { assetEntry ->
                    assetEntry.key to assetEntry.value.sumOf { input -> input.amount.longValue() }
                }

        if (inputAssets.isEmpty()) return false

        val outputAssets =
            outputs
                .flatMap { output ->
                    val assets = output.getAssets()
                    if (assets.isEmpty()) return@flatMap emptyList()
                    assets
                }.groupBy { it.assetId }
                .entries
                .associate { entry ->
                    entry.key.toString() to entry.value.sumOf { out -> out.amount }
                }

        return inputAssets.any { (assetId, assetInputAmount) ->
            val assetOutputAmount = outputAssets[assetId]
            if (assetOutputAmount != null) {
                assetInputAmount > assetOutputAmount
            } else {
                return@any false
            }
        }
    }

    private fun buildExtensionOut(
        inputs: List<ArkCoin>,
        outputs: List<ArkTxOut>,
        extensionPackets: List<ExtensionPacket>,
    ): TxOut? {
        val packets =
            buildList {
                val assetPacket = buildAssetPacket(inputs, outputs)
                if (assetPacket != null) {
                    add(assetPacket)
                }

                extensionPacketProviders?.forEach { provider ->
                    addAll(provider.buildPackets(inputs))
                }

                if (extensionPackets.isNotEmpty()) {
                    addAll(extensionPackets)
                }
            }

        return if (packets.isNotEmpty()) Extension(packets).toTransactionOutput() else null
    }

    private fun buildAssetPacket(
        inputs: List<ArkCoin>,
        outputs: List<ArkTxOut>,
    ): ExtensionPacket? {
        val assetInputs =
            inputs.flatMap { input ->
                if (input.assets.isNullOrEmpty()) return@flatMap emptyList()
                input.assets.map { asset ->
                    Triple(asset.id, input.outpoint.index.toInt(), asset.amount.longValue())
                }
            }

        val assetOutputs =
            outputs.flatMapIndexed { index, output ->
                val assets = output.getAssets()
                if (assets.isEmpty()) return@flatMapIndexed emptyList()
                assets.map { asset ->
                    Triple(asset.assetId.toString(), index, asset.amount)
                }
            }

        val changeOutputIndex = outputs.lastIndex

        return AssetPacketBuilder.buildPacket(
            assetInputs,
            assetOutputs,
            changeOutputIndex,
        )
    }

    companion object {
        private const val LOG_TAG = "SpendingServiceImpl"
    }
}
