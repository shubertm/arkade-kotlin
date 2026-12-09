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
     * Derives a new contract for the specified [purpose] and requested lifecycle [state].
     *
     * For HD wallets, this derives a contract with a fresh signing descriptor by advancing the descriptor index.
     * For single-key wallets, this derives a contract using the fixed account descriptor.
     *
     * **Note:** For [ArkContract.Purpose.SEND_TO_SELF], providers ignore the requested [state]. Single-key providers return
     * [ContractState.ACTIVE], and HD providers return [ContractState.INACTIVE] or [ContractState.AWAITING_FUNDS_BEFORE_DEACTIVATE].
     * The service passes the provider-returned state to persistence.
     *
     * @param purpose The purpose of the derived contract (e.g., BOARDING, SEND_TO_SELF, etc.).
     * @param state The requested initial [ContractState] (ignored for [ArkContract.Purpose.SEND_TO_SELF]); defaults to [ContractState.ACTIVE].
     * @param metadata Optional key-value metadata to store alongside the contract.
     * @return The derived [ArkContract].
     */
    suspend fun derive(
        purpose: ArkContract.Purpose,
        state: ContractState = ContractState.ACTIVE,
        metadata: Map<String, String>? = null,
    ): ArkContract

    /**
     * Derives a contract for the specified [purpose] and requested lifecycle [state], considering a list of [inputContracts]
     * for descriptor recycling.
     *
     * Descriptor recycling eligibility is based on descriptor ownership and stored contract recyclability (rejecting scripts
     * that are currently ACTIVE, AWAITING_FUNDS_BEFORE_DEACTIVATE, or invoice-sourced in storage), without evaluating spendable funds.
     * An owned input contract absent from storage (or in an inactive state) can be selected, while a stored ACTIVE contract is rejected.
     * If saving a recycled contract fails because the script is unrecyclable, derivation falls back to deriving without
     * [inputContracts]. For HD wallets, this advances to a fresh signing descriptor index; for single-key wallets, it uses
     * the fixed account descriptor saved via the ordinary replacement path.
     *
     * **Note:** For [ArkContract.Purpose.SEND_TO_SELF], providers ignore the requested [state]. Single-key providers return
     * [ContractState.ACTIVE], and HD providers return [ContractState.INACTIVE] or [ContractState.AWAITING_FUNDS_BEFORE_DEACTIVATE].
     * The service passes the provider-returned state to persistence.
     *
     * @param purpose The purpose of the derived contract.
     * @param inputContracts A list of input contracts whose descriptors may be recycled for send-to-self purposes.
     * @param state The requested initial [ContractState] (ignored for [ArkContract.Purpose.SEND_TO_SELF]); defaults to [ContractState.ACTIVE].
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
