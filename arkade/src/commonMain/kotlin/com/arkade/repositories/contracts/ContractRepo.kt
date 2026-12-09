package com.arkade.repositories.contracts

import com.arkade.core.bitcoin.Network
import com.arkade.core.contracts.ArkContract
import com.arkade.core.contracts.ContractState
import com.arkade.storage.db.entities.ContractEntity

/**
 * Repository interface for persisting and retrieving [ArkContract] instances.
 *
 * [ContractRepo] abstracts the contract storage layer, allowing callers to save and
 * retrieve contracts without depending on the underlying database implementation.
 *
 * @see ContractRepoImpl
 */
interface ContractRepo {
    /**
     * Persists an [ArkContract] to the local database.
     *
     * The contract's `scriptPubKey` (derived from [ArkContract.getScriptPubKey] for the given
     * [network]) is used as the primary key. Saving a contract with the same `scriptPubKey`
     * replaces any existing entry.
     *
     * @param contract the contract to persist.
     * @param state the [ContractState] to associate with this contract.
     * @param walletId the identifier of the wallet that owns this contract.
     * @param network the Bitcoin network used to derive the `scriptPubKey`.
     */
    suspend fun save(
        contract: ArkContract,
        state: ContractState,
        network: Network,
        metadata: Map<String, String>?,
    )

    /**
     * Persists an [ArkContract] with a recycled descriptor/script, ensuring atomic replacement rules.
     *
     * @param contract The contract to persist.
     * @param state The target [ContractState].
     * @param network The Bitcoin network used to derive scriptPubKey.
     * @param metadata Optional metadata map.
     * @return `true` if the recycled contract was successfully saved, `false` otherwise.
     */
    suspend fun saveRecycled(
        contract: ArkContract,
        state: ContractState,
        network: Network,
        metadata: Map<String, String>?,
    ): Boolean

    /**
     * Retrieves a single [ArkContract] by its P2TR `scriptPubKey`.
     *
     * @param scriptPubKey the hex-encoded scriptPubKey that identifies the contract.
     * @return the [ArkContract] matching the given [scriptPubKey].
     * @throws IllegalArgumentException if no contract with the given [scriptPubKey] exists.
     */
    suspend fun get(scriptPubKey: String): Triple<ArkContract?, ContractState?, Map<String, String>?>

    /**
     * Retrieves all persisted [ArkContract] instances belonging to the specified wallets.
     *
     * **Note:** When both [scripts] and [contractTypes] filters are non-empty, they combine as an **OR** disjunction
     * (matching contracts with either a script in [scripts] OR a contract type in [contractTypes]), rather than an intersection.
     *
     * @param walletIds the identifiers of the wallets whose contracts should be retrieved.
     * @param scripts Optional filter array for scriptPubKeys (combined via OR with [contractTypes]).
     * @param contractTypes Optional filter array for contract type identifiers (combined via OR with [scripts]).
     * @param state Optional filter for lifecycle state (combined via AND).
     * @return a list of all stored contracts for the given wallet, or throws if none are found.
     * @throws IllegalArgumentException if the database contains no contracts for [walletIds].
     */
    suspend fun getAll(
        walletIds: Array<String>? = null,
        scripts: Array<String>? = null,
        contractTypes: Array<String>? = null,
        state: ContractState? = null,
    ): List<ArkContract>

    /**
     * Retrieves all persisted [ArkContract] instances belonging to the specified wallet.
     *
     * **Note:** When both [scripts] and [contractTypes] filters are non-empty, they combine as an **OR** disjunction
     * (matching contracts with either a script in [scripts] OR a contract type in [contractTypes]), rather than an intersection.
     *
     * @param walletId the identifier of the wallet whose contracts should be retrieved.
     * @param scripts Optional filter array for scriptPubKeys (combined via OR with [contractTypes]).
     * @param contractTypes Optional filter array for contract type identifiers (combined via OR with [scripts]).
     * @param state Optional filter for lifecycle state (combined via AND).
     * @return a list of all stored contracts for the given wallet, or throws if none are found.
     * @throws IllegalArgumentException if the database contains no contracts for [walletId].
     */
    suspend fun getAll(
        walletId: String,
        scripts: Array<String>? = null,
        contractTypes: Array<String>? = null,
        state: ContractState? = null,
    ): List<ArkContract>

    /**
     * Retrieves raw [ContractEntity] rows for [walletId], filtered by optional scripts, contract types, and state.
     *
     * **Note:** When both [scripts] and [contractTypes] filters are non-empty, they combine as an **OR** disjunction.
     *
     * @param walletId The wallet identifier.
     * @param scripts Optional filter array for scriptPubKeys (combined via OR with [contractTypes]).
     * @param contractTypes Optional filter array for contract type identifiers (combined via OR with [scripts]).
     * @param state Optional filter for lifecycle state (combined via AND).
     * @return List of matching [ContractEntity] instances.
     */
    suspend fun getAllEntities(
        walletId: String,
        scripts: Array<String>? = null,
        contractTypes: Array<String>? = null,
        state: ContractState? = null,
    ): List<ContractEntity>

    /**
     * Deletes all persisted [ArkContract] instances belonging to the specified wallet.
     *
     * @param walletId the identifier of the wallet whose contracts should be deleted.
     */
    suspend fun deleteAll(walletId: String)

    /**
     * Deletes all persisted [ArkContract] instances across all wallets.
     */
    suspend fun deleteAll()
}
