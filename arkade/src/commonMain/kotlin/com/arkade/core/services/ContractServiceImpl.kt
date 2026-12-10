package com.arkade.core.services

import com.arkade.core.EventHandlingExtensions.safelyHandleEvent
import com.arkade.core.contracts.ArkContract
import com.arkade.core.contracts.ContractState
import com.arkade.core.events.EventHandler
import com.arkade.core.events.NewContractActionEvent
import com.arkade.core.taproot.pubKeyFromTaprootDescriptor
import com.arkade.core.toXOnlyPubKey
import com.arkade.core.wallet.Wallet
import com.arkade.utils.Log
import com.arkade.utils.debug
import com.arkade.utils.info
import com.arkade.utils.warning
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Implementation of [ContractService] backed by a [Wallet] instance and an event dispatcher.
 *
 * Serializes derivation and import operations with a [Mutex] to guarantee thread safety and prevent race conditions
 * when persisting contracts or recycling descriptors. Upon successful contract derivation or import, fires
 * a [NewContractActionEvent] to all registered [eventHandlers].
 *
 * @param wallet The wallet instance used to derive, validate, and persist contracts.
 * @param eventHandlers Event handlers notified when a new contract action occurs.
 */
class ContractServiceImpl(
    private val wallet: Wallet,
    private val eventHandlers: Iterable<EventHandler<NewContractActionEvent>>,
) : ContractService {
    private val mutex = Mutex()

    /**
     * Derives a contract for the specified [purpose] and requested lifecycle [state].
     *
     * **Note:** For [ArkContract.Purpose.SEND_TO_SELF], the address provider ignores the requested [state]. Single-key providers
     * return [ContractState.ACTIVE], and HD providers return [ContractState.INACTIVE] or [ContractState.AWAITING_FUNDS_BEFORE_DEACTIVATE].
     * The service passes the provider-returned state to persistence.
     *
     * @param purpose The purpose of the derived contract.
     * @param state The requested initial [ContractState] (ignored for [ArkContract.Purpose.SEND_TO_SELF]).
     * @param metadata Optional metadata to store alongside the contract.
     * @return The derived [ArkContract].
     */
    override suspend fun derive(
        purpose: ArkContract.Purpose,
        state: ContractState,
        metadata: Map<String, String>?,
    ): ArkContract = deriveContract(purpose, state, metadata = metadata)

    /**
     * Derives a contract for the specified [purpose] and requested lifecycle [state], considering [inputContracts] for descriptor recycling.
     *
     * **Note:** For [ArkContract.Purpose.SEND_TO_SELF], the address provider ignores the requested [state]. Single-key providers
     * return [ContractState.ACTIVE], and HD providers return [ContractState.INACTIVE] or [ContractState.AWAITING_FUNDS_BEFORE_DEACTIVATE].
     * The service passes the provider-returned state to persistence.
     *
     * @param purpose The purpose of the derived contract.
     * @param inputContracts Input contracts candidate for descriptor recycling.
     * @param state The requested initial [ContractState] (ignored for [ArkContract.Purpose.SEND_TO_SELF]).
     * @param metadata Optional metadata to store alongside the contract.
     * @return The derived [ArkContract].
     */
    override suspend fun derive(
        purpose: ArkContract.Purpose,
        inputContracts: List<ArkContract>,
        state: ContractState,
        metadata: Map<String, String>?,
    ): ArkContract = deriveContract(purpose, state, inputContracts, metadata)

    /**
     * Imports [contract] into the wallet with the given [state] and [metadata].
     *
     * Ensures that the contract's server key matches the wallet's server signer key before saving.
     * Triggers a [NewContractActionEvent] upon completion.
     *
     * @param contract The contract to import.
     * @param state The lifecycle state to assign to the contract.
     * @param metadata Optional metadata to store alongside the contract.
     * @throws UnsupportedOperationException If the contract's server key differs from the wallet's server key.
     */
    override suspend fun import(
        contract: ArkContract,
        state: ContractState,
        metadata: Map<String, String>?,
    ) {
        val contract =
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

    /**
     * Internal helper to derive a contract under lock, handle script recycling fallbacks, and dispatch action events.
     *
     * Calls [Wallet.getNextContract] to derive a contract. **Note** that for [ArkContract.Purpose.SEND_TO_SELF], the provider ignores
     * the requested [state] parameter (single-key returns [ContractState.ACTIVE], HD returns [ContractState.INACTIVE] or
     * [ContractState.AWAITING_FUNDS_BEFORE_DEACTIVATE]), and the service passes this provider-returned state to persistence.
     *
     * If saving a recycled contract fails because the script is unrecyclable, derivation falls back to calling
     * [Wallet.getNextContract] without [inputContracts]. For HD wallets, this advances to a fresh signing descriptor index;
     * for single-key wallets, it uses the fixed account descriptor and saves the contract through the ordinary replacement path.
     */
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

                val (contract, newState, meta) = wallet.getNextContract(purpose, state, inputContracts)

                val metadata = mergeContractMetadata(metadata, meta)

                val (savedContract, isSaved) = wallet.trySaveRecycledContract(contract, newState, metadata)
                if (!isSaved) {
                    Log.warning(
                        LOG_TAG,
                        "Cannot persist existing contract: script is unrecyclable",
                    )
                    val (contract, newState, meta) =
                        wallet.getNextContract(
                            purpose,
                            state,
                            null,
                        )

                    val metadata = mergeContractMetadata(metadata, meta)
                    val savedContract = wallet.saveContract(contract, newState, metadata)
                    return@withLock savedContract
                }

                savedContract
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

    /**
     * Merges explicit [metadata] with contract-provided [extraMeta], giving precedence to [metadata].
     */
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
