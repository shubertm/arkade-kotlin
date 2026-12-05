package com.arkade.core.services

import com.arkade.core.contracts.ArkContract
import com.arkade.core.contracts.ContractState

interface ContractService {
    suspend fun derive(
        walletId: String,
        purpose: ArkContract.Purpose,
        state: ContractState = ContractState.ACTIVE,
        metadata: Map<String, String>? = null,
    ): ArkContract

    suspend fun derive(
        walletId: String,
        purpose: ArkContract.Purpose,
        inputContracts: List<ArkContract>,
        state: ContractState = ContractState.ACTIVE,
        metadata: Map<String, String>? = null,
    ): ArkContract

    suspend fun import(
        contract: ArkContract,
        state: ContractState = ContractState.ACTIVE,
        metadata: Map<String, String>? = null,
    )
}
