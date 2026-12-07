package com.arkade.core.services

import com.arkade.core.EventHandlingExtensions.safelyHandleEvent
import com.arkade.core.contracts.ArkContract
import com.arkade.core.contracts.ContractState
import com.arkade.core.events.EventHandler
import com.arkade.core.events.NewContractActionEvent
import com.arkade.core.taproot.pubKeyFromTaprootDescriptor
import com.arkade.core.toXOnlyPubKey
import com.arkade.core.wallet.Wallet
import com.arkade.storage.db.entities.ContractEntity
import com.arkade.utils.Log
import com.arkade.utils.debug
import com.arkade.utils.info
import com.arkade.utils.warning
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class ContractServiceImpl(
    private val wallet: Wallet,
    private val eventHandlers: Iterable<EventHandler<NewContractActionEvent>>,
) : ContractService {
    private val mutex = Mutex()

    override suspend fun derive(
        purpose: ArkContract.Purpose,
        state: ContractState,
        metadata: Map<String, String>?,
    ): ArkContract = deriveContract(purpose, state, metadata = metadata)

    override suspend fun derive(
        purpose: ArkContract.Purpose,
        inputContracts: List<ArkContract>,
        state: ContractState,
        metadata: Map<String, String>?,
    ): ArkContract = deriveContract(purpose, state, inputContracts, metadata)

    override suspend fun import(
        contract: ArkContract,
        state: ContractState,
        metadata: Map<String, String>?,
    ) {
        mutex.withLock {
            Log.debug(LOG_TAG, "Importing contract for wallet ${wallet.id} with state $state")

            val contractServerKey =
                if (contract.serverDescriptor != null) {
                    pubKeyFromTaprootDescriptor(contract.serverDescriptor)
                        .toXOnlyPubKey()
                        .value
                        .toHex()
                } else {
                    null
                }

            if (contractServerKey != null &&
                contractServerKey !=
                wallet.serverInfo.signerPubKey.value
                    .toHex()
            ) {
                Log.warning(
                    LOG_TAG,
                    "Cannot import contract for wallet ${wallet.id}: server key mismatch",
                )
                throw UnsupportedOperationException("Cannot import contract with different server key")
            }

            wallet.saveContract(contract, state, metadata)
        }

        val newContractActionEvent = NewContractActionEvent(contract)
        eventHandlers.safelyHandleEvent(newContractActionEvent)
        Log.info(
            LOG_TAG,
            "Imported contract for wallet ${wallet.id} (tyoe=${contract.type}, script=${contract.getScriptPubKey(
                wallet.serverInfo.network,
            )})",
        )
    }

    private suspend fun deriveContract(
        purpose: ArkContract.Purpose,
        state: ContractState,
        inputContracts: List<ArkContract>? = null,
        metadata: Map<String, String>? = null,
    ): ArkContract {
        val contract =
            mutex.withLock {
                Log.debug(
                    LOG_TAG,
                    "Deriving $purpose contract for wallet ${wallet.id} with state $state, inputContracts: ${inputContracts?.size}",
                )

                val (contract, state, meta) = wallet.getNextContract(purpose, state, inputContracts)

                val metadata = mergeContractMetadata(metadata, meta)

                val network = wallet.serverInfo.network
                val script = contract.getScriptPubKey(network)

                val (existingContract, existingState, existingMeta) = wallet.getContract(script)
                if (existingContract != null && existingState != null) {
                    val existingEntity = ContractEntity.fromContract(existingContract, existingState, network, existingMeta)
                    if (existingEntity.isNotRecyclable()) {
                        Log.warning(
                            LOG_TAG,
                            "Cannot persist existing contract: script is unrecyclable",
                        )
                        val (contract, state, meta) =
                            wallet.getNextContract(
                                purpose,
                                state,
                                null,
                            )

                        val metadata = mergeContractMetadata(metadata, meta)
                        wallet.saveContract(contract, state, metadata)
                        return@withLock contract
                    }
                }

                wallet.saveContract(contract, state, metadata)

                contract
            }

        val newContractActionEvent = NewContractActionEvent(contract)
        eventHandlers.safelyHandleEvent(newContractActionEvent)

        val scriptPubKey = contract.getScriptPubKey(wallet.serverInfo.network)
        Log.info(
            LOG_TAG,
            "Derived $purpose contract for wallet ${wallet.id} (type=${contract.type}, script=$scriptPubKey)",
        )

        return contract
    }

    private fun mergeContractMetadata(
        metadata: Map<String, String>?,
        extraMeta: Map<String, String>?,
    ): Map<String, String>? =
        metadata?.let { metadata ->
            extraMeta?.let { meta ->
                meta.toMutableMap().also {
                    it.putAll(metadata)
                }
            } ?: metadata
        } ?: extraMeta

    companion object {
        const val LOG_TAG = "ContractServiceImpl"
    }
}
