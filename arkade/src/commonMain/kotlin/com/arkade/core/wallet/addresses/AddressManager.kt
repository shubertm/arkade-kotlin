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
     * Note: For [ArkContract.Purpose.SEND_TO_SELF], underlying address providers ignore the requested [state].
     * Single-key providers return [ContractState.ACTIVE], and HD providers return [ContractState.INACTIVE]
     * (when recycling a descriptor) or [ContractState.AWAITING_FUNDS_BEFORE_DEACTIVATE] (when deriving a fresh descriptor index).
     *
     * @param purpose The purpose for the contract (e.g. BOARDING, SEND_TO_SELF).
     * @param state The requested lifecycle state for the contract (ignored for [ArkContract.Purpose.SEND_TO_SELF]).
     * @param inputContracts Optional input contracts candidate for descriptor recycling.
     * @return A [Triple] containing the derived [ArkContract], the provider-selected [ContractState], and optional metadata.
     */
    suspend fun getNextContract(
        purpose: ArkContract.Purpose,
        state: ContractState,
        inputContracts: List<ArkContract>? = null,
    ): Triple<ArkContract, ContractState, Map<String, String>?>
}
