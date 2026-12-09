package com.arkade.core.wallet

import com.arkade.core.contracts.ArkContract
import com.arkade.core.contracts.ContractState
import com.arkade.storage.db.entities.ContractEntity

/**
 * Interface for managing contract persistence, script recycling, and contract queries on a wallet.
 */
interface ContractManager {
    /**
     * Attempts to save a contract whose descriptor/script is being recycled.
     *
     * Returns `true` if the contract was saved successfully, or `false` if the script is unrecyclable
     * (e.g. if an existing ACTIVE contract with the same script cannot be safely overwritten).
     *
     * @param contract The contract to persist.
     * @param state The lifecycle [ContractState] to record.
     * @param metadata Optional metadata key-value map.
     * @return `true` if the recycled contract was persisted, `false` otherwise.
     */
    suspend fun trySaveRecycledContract(
        contract: ArkContract,
        state: ContractState,
        metadata: Map<String, String>? = null,
    ): Pair<ArkContract, Boolean>

    /**
     * Retrieves a contract, its lifecycle state, and its metadata by P2TR scriptPubKey.
     *
     * @param scriptPubKey The hex-encoded P2TR scriptPubKey.
     * @return A [Triple] containing the reconstructed [ArkContract] (or `null`), its [ContractState] (or `null`), and metadata (or `null`).
     */
    suspend fun getContract(scriptPubKey: String): Triple<ArkContract?, ContractState?, Map<String, String>?>

    /**
     * Retrieves raw [ContractEntity] records filtered by optional scripts, contract types, and state.
     *
     * **Note:** When both [scripts] and [contractTypes] filters are non-empty, they combine as an **OR** disjunction
     * (matching rows with either a script in [scripts] OR a type in [contractTypes]), rather than an intersection.
     *
     * @param scripts Optional filter array for scriptPubKeys (combined via OR with [contractTypes]).
     * @param contractTypes Optional filter array for contract type identifiers (combined via OR with [scripts]).
     * @param state Optional filter for lifecycle state (combined via AND).
     * @return A list of matching [ContractEntity] instances.
     */
    suspend fun getContractEntities(
        scripts: Array<String>? = null,
        contractTypes: Array<String>? = null,
        state: ContractState? = null,
    ): List<ContractEntity>
}
