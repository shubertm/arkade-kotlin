package com.arkade.core.services

import com.arkade.core.EventHandlingExtensions.safelyHandleEvent
import com.arkade.core.contracts.ArkContract
import com.arkade.core.contracts.ContractState
import com.arkade.core.events.EventHandler
import com.arkade.core.events.NewContractActionEvent
import com.arkade.core.taproot.taprootDescriptor
import com.arkade.core.wallet.Wallet
import com.arkade.network.ArkadeClient
import com.arkade.repositories.contracts.ContractRepo
import com.arkade.utils.Log
import com.arkade.utils.debug
import com.arkade.utils.info
import com.arkade.utils.warning

class ContractServiceImpl(
    private val wallet: Wallet,
    client: ArkadeClient,
    contractRepo: ContractRepo,
    private val eventHandlers: Iterable<EventHandler<NewContractActionEvent>>,
) : ContractService {
    override suspend fun derive(
        walletId: String,
        purpose: ArkContract.Purpose,
        state: ContractState,
        metadata: Map<String, String>,
    ): ArkContract = deriveContract(walletId, purpose, emptyList(), state, metadata)

    override suspend fun derive(
        walletId: String,
        purpose: ArkContract.Purpose,
        inputContracts: List<ArkContract>,
        state: ContractState,
        metadata: Map<String, String>,
    ): ArkContract = deriveContract(walletId, purpose, inputContracts, state, metadata)

    override suspend fun import(
        walletId: String,
        contract: ArkContract,
        state: ContractState,
        metadata: Map<String, String>,
    ) {
        Log.debug(LOG_TAG, "Importing contract for wallet ${wallet.id} with state $state")

        val contractServerDescriptor = contract.serverDescriptor
        if (contractServerDescriptor != null && contractServerDescriptor != wallet.serverInfo.signerPubKey.taprootDescriptor()) {
            Log.warning(LOG_TAG, "Cannot import contract for wallet ${wallet.id}: server key mismatch")
            throw UnsupportedOperationException("Cannot import contract with different server key")
        }

        wallet.saveContract(contract, state, metadata)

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
        walletId: String,
        purpose: ArkContract.Purpose,
        inputContracts: List<ArkContract>,
        state: ContractState,
        metadata: Map<String, String>,
    ): ArkContract {
        Log.debug(LOG_TAG, "Deriving $purpose contract for wallet $walletId with state $state, inputContracts: ${inputContracts.size}")

        val (contract, entity) = wallet.addressProvider.getNextContract(purpose, state, inputContracts)

        wallet.saveContract(contract, state, metadata)

        val newContractActionEvent = NewContractActionEvent(contract)
        eventHandlers.safelyHandleEvent(newContractActionEvent)

        Log.info(LOG_TAG, "Derived $purpose contract for wallet $walletId (type=${entity.type}, script=${entity.scriptPubKey})")

        return contract
    }

    companion object {
        const val LOG_TAG = "ContractServiceImpl"
    }
}
