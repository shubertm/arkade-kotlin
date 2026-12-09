package com.arkade.core.wallet.addresses

import com.arkade.core.contracts.ArkContract
import com.arkade.core.contracts.ContractState

/**
 * Manages descriptor resolution and contract derivation for a wallet.
 */
interface AddressManager {
    /** The underlying [AddressProvider] used for descriptor management. */
    val addressProvider: AddressProvider

    /**
     * Derives the next [ArkContract] for the given [purpose], [state], and optional [inputContracts].
     *
     * @param purpose The purpose for the contract (e.g. BOARDING, SEND_TO_SELF).
     * @param state The lifecycle state to assign to the new contract.
     * @param inputContracts Optional input contracts candidate for descriptor recycling.
     * @return A [Triple] containing the derived [ArkContract], its target [ContractState], and optional metadata.
     */
    suspend fun getNextContract(
        purpose: ArkContract.Purpose,
        state: ContractState,
        inputContracts: List<ArkContract>? = null,
    ): Triple<ArkContract, ContractState, Map<String, String>?>
}
