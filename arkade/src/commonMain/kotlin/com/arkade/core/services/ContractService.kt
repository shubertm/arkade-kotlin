package com.arkade.core.services

import com.arkade.core.contracts.ArkContract
import com.arkade.core.contracts.ContractState

interface ContractService {
    suspend fun derive(
        purpose: ArkContract.Purpose,
        state: ContractState,
        metadata: Map<String, String>? = null,
    ): ArkContract

    suspend fun derive(
        purpose: ArkContract.Purpose,
        state: ContractState,
        inputContracts: List<ArkContract>,
        metadata: Map<String, String>? = null,
    ): ArkContract

    suspend fun import(
        contract: ArkContract,
        state: ContractState,
        metadata: Map<String, String>,
    )
}
