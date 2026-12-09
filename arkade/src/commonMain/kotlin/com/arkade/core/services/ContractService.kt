package com.arkade.core.services

import com.arkade.core.contracts.ArkContract
import com.arkade.core.contracts.ContractState

/**
 * Service interface for deriving and importing [ArkContract] instances for a wallet.
 *
 * Provides operations to derive new contracts for specific purposes (such as boarding, payments, or send-to-self)
 * or import existing contracts into the wallet.
 */
interface ContractService {
    /**
     * Derives a new contract for the specified [purpose] and lifecycle [state].
     *
     * @param purpose The purpose of the derived contract (e.g., BOARDING, SEND_TO_SELF, etc.).
     * @param state The initial [ContractState] to associate with the derived contract; defaults to [ContractState.ACTIVE].
     * @param metadata Optional key-value metadata to store alongside the contract.
     * @return The derived [ArkContract].
     */
    suspend fun derive(
        purpose: ArkContract.Purpose,
        state: ContractState = ContractState.ACTIVE,
        metadata: Map<String, String>? = null,
    ): ArkContract

    /**
     * Derives a contract for the specified [purpose] and lifecycle [state], considering a list of [inputContracts]
     * for descriptor recycling.
     *
     * @param purpose The purpose of the derived contract.
     * @param inputContracts A list of input contracts whose descriptors may be recycled for send-to-self purposes.
     * @param state The initial [ContractState] to associate with the derived contract; defaults to [ContractState.ACTIVE].
     * @param metadata Optional key-value metadata to store alongside the contract.
     * @return The derived [ArkContract].
     */
    suspend fun derive(
        purpose: ArkContract.Purpose,
        inputContracts: List<ArkContract>,
        state: ContractState = ContractState.ACTIVE,
        metadata: Map<String, String>? = null,
    ): ArkContract

    /**
     * Imports an existing [ArkContract] into the wallet with the specified lifecycle [state] and [metadata].
     *
     * Validates that the contract's server key matches the wallet's server signer key before persisting.
     *
     * @param contract The contract to import.
     * @param state The initial [ContractState] for the imported contract; defaults to [ContractState.ACTIVE].
     * @param metadata Optional key-value metadata to attach to the imported contract.
     * @throws UnsupportedOperationException If the contract's server key does not match the wallet's server key.
     */
    suspend fun import(
        contract: ArkContract,
        state: ContractState = ContractState.ACTIVE,
        metadata: Map<String, String>? = null,
    )
}
