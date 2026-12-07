package com.arkade.core.wallet

import com.arkade.core.contracts.ArkContract
import com.arkade.core.contracts.ContractState
import com.arkade.storage.db.entities.ContractEntity

interface ContractManager {
    suspend fun trySaveRecycledContract(
        contract: ArkContract,
        state: ContractState,
        metadata: Map<String, String>? = null,
    ): Boolean

    suspend fun getContract(scriptPubKey: String): Triple<ArkContract?, ContractState?, Map<String, String>?>

    suspend fun getContractEntities(
        scripts: Array<String>? = null,
        contractTypes: Array<String>? = null,
        state: ContractState? = null,
    ): List<ContractEntity>
}
