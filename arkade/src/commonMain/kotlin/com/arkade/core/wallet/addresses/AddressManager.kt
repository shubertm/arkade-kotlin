package com.arkade.core.wallet.addresses

import com.arkade.core.contracts.ArkContract
import com.arkade.core.contracts.ContractState

interface AddressManager {
    val addressProvider: AddressProvider

    suspend fun getNextContract(
        purpose: ArkContract.Purpose,
        state: ContractState,
        inputContracts: List<ArkContract>? = null,
    ): Triple<ArkContract, ContractState, Map<String, String>?>
}
