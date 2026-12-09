package com.arkade.core.wallet.addresses

import com.arkade.core.contracts.ArkContract
import com.arkade.core.contracts.ContractState

/**
 * Provides wallet-specific output descriptors used for receiving funds and signing.
 *
 * Implementations know how to derive the next descriptor to use for signing and how to
 * recognize descriptors that belong to the wallet they represent.
 */
interface AddressProvider {
    /**
     * Checks whether the given descriptor belongs to this wallet.
     *
     * @param descriptor The output descriptor to check.
     * @return `true` if `descriptor` is one of this wallet's own descriptors, `false` otherwise.
     */
    suspend fun isOurDescriptor(descriptor: String): Boolean

    /**
     * Retrieves the next output descriptor that should be used for signing.
     *
     * @return The next signing descriptor.
     */
    suspend fun getNextSigningDescriptor(): String

    /**
     * Derives the next [ArkContract] for the given [purpose], [state], and optional [inputContracts].
     *
     * **Note:** For [ArkContract.Purpose.SEND_TO_SELF], implementations ignore the requested [state]. Single-key
     * providers return [ContractState.ACTIVE], and HD providers return [ContractState.INACTIVE] (when recycling
     * a descriptor) or [ContractState.AWAITING_FUNDS_BEFORE_DEACTIVATE] (when deriving a fresh descriptor index).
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
