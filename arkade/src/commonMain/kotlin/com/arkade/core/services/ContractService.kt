package com.arkade.core.services

import com.arkade.core.contracts.ArkContract
import com.arkade.core.contracts.ContractState

interface ContractService {
    suspend fun derive(
        purpose: ArkContract.Purpose,
        state: ContractState,
        metadata: Map<String, String>,
    ): ArkContract

    suspend fun derive(
        purpose: ArkContract.Purpose,
        inputContracts: List<ArkContract>,
        state: ContractState,
        metadata: Map<String, String>,
    ): ArkContract

    suspend fun import(
        contract: ArkContract,
        state: ContractState,
        metadata: Map<String, String>,
    )
}
