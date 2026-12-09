package com.arkade.storage

import com.arkade.core.contracts.ContractState
import com.arkade.storage.db.entities.ContractEntity

/**
 * Storage interface for [ContractEntity] persistence operations.
 *
 * [ContractStorage] abstracts DAO access, allowing higher layers such as [ContractRepo]
 * to operate on contracts without depending directly on Room.
 *
 * @see ContractStorageImpl
 */
interface ContractStorage {
    /**
     * Upserts a [ContractEntity] into the database.
     *
     * If a contract with the same `scriptPubKey` already exists, it is replaced.
     *
     * @param contract the entity to save or update.
     */
    suspend fun save(contract: ContractEntity)

    /**
     * Attempts to save a recycled [ContractEntity] atomically.
     *
     * @param contract The contract entity to save.
     * @return `true` if saved successfully, `false` if existing script is not recyclable.
     */
    suspend fun saveRecycled(contract: ContractEntity): Boolean

    /**
     * Retrieves a single [ContractEntity] by its primary key.
     *
     * @param scriptPubKey the hex-encoded P2TR scriptPubKey identifying the contract.
     * @return the matching [ContractEntity], or `null` if none exists.
     */
    suspend fun get(scriptPubKey: String): ContractEntity?

    /**
     * Retrieves all stored [ContractEntity] rows for the given wallet.
     *
     * @param walletIds the identifiers of the wallets whose contracts should be retrieved.
     * @return a list of persisted contract entities for [walletIds], or an empty list if none exist.
     */
    suspend fun getAll(
        walletIds: Array<String>,
        scripts: Array<String>,
        contractTypes: Array<String>,
        state: ContractState? = null,
    ): List<ContractEntity>

    /**
     * Retrieves all stored [ContractEntity] rows for the given wallet.
     *
     * **Note:** When both [scripts] and [contractTypes] filters are non-empty, they combine as an **OR** disjunction
     * (matching rows with either a script in [scripts] OR a contract type in [contractTypes]), rather than an intersection.
     *
     * @param walletId the identifier of the wallet whose contracts should be retrieved.
     * @param scripts Optional filter array for scriptPubKeys (combined via OR with [contractTypes]).
     * @param contractTypes Optional filter array for contract type identifiers (combined via OR with [scripts]).
     * @param state Optional filter for lifecycle state (combined via AND).
     * @return a list of persisted contract entities for [walletId], or an empty list if none exist.
     */
    suspend fun getAll(
        walletId: String,
        scripts: Array<String>? = null,
        contractTypes: Array<String>? = null,
        state: ContractState? = null,
    ): List<ContractEntity>

    /**
     * Deletes all stored [ContractEntity] rows for the given wallet.
     *
     * @param walletId the identifier of the wallet whose contracts should be deleted.
     */
    suspend fun deleteAll(walletId: String)

    /**
     * Deletes all stored [ContractEntity] rows across all wallets.
     */
    suspend fun deleteAll()
}
