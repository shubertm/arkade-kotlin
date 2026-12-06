package com.arkade.core.wallet

import com.arkade.core.contracts.ContractState
import com.arkade.storage.db.entities.ContractEntity

interface ContractManager {
    suspend fun getContractEntities(
        scripts: Array<String>? = null,
        contractTypes: Array<String>? = null,
        state: ContractState? = null,
    ): List<ContractEntity>
}
