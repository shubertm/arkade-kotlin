package com.arkade.core.services

import com.arkade.core.contracts.ArkContract
import com.arkade.core.contracts.ContractState
import com.arkade.core.wallet.Wallet
import com.arkade.core.wallet.addresses.AddressProvider
import com.arkade.network.ArkadeClient
import com.arkade.repositories.contracts.ContractRepo
import com.arkade.utils.Log
import com.arkade.utils.debug
import com.arkade.utils.info

class ContractServiceImpl(
    private val wallet: Wallet,
    client: ArkadeClient,
    contractRepo: ContractRepo,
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
        TODO("Not yet implemented")
    }

    private suspend fun deriveContract(
        walletId: String,
        purpose: ArkContract.Purpose,
        inputContracts: List<ArkContract>,
        state: ContractState,
        metadata: Map<String, String>,
    ): ArkContract {
        Log.debug(LOG_TAG, "Deriving $purpose contract for wallet $walletId with state $state, inputContracts: ${inputContracts.size}")
        val addressProvider: AddressProvider = wallet.addressProvider
        val (contract, entity) = addressProvider.getNextContract(purpose, state, inputContracts)

        wallet.saveContract(contract, state, metadata)

        // Handle new contract event in wallet
        Log.info(LOG_TAG, "Derived $purpose contract for wallet $walletId (type=${entity.type}, script=${entity.scriptPubKey})")

        return contract
    }

    companion object {
        const val LOG_TAG = "ContractServiceImpl"
    }
}
