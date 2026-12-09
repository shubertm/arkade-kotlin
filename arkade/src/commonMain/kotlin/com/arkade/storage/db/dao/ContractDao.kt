package com.arkade.storage.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.arkade.core.contracts.ContractState
import com.arkade.storage.db.entities.ContractEntity

/**
 * Room DAO for [ContractEntity] persistence.
 *
 * Provides suspend functions for upserting, querying by primary key, listing contracts by wallet,
 * and deleting contracts by wallet from the `contracts` table.
 */
@Dao
interface ContractDao {
    /**
     * Upserts a [ContractEntity] into the `contracts` table.
     *
     * If a row with the same `scriptPubKey` already exists, it is replaced.
     *
     * @param contract the entity to insert or replace.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(contract: ContractEntity)

    /**
     * Saves a recycled [ContractEntity] in a Room transaction if the existing contract (if any) is recyclable.
     *
     * @param contract The contract entity to save.
     * @return `true` if saved successfully, `false` if the existing contract is not recyclable.
     */
    @Transaction
    suspend fun saveRecycled(contract: ContractEntity): Boolean {
        val existingEntity = get(contract.scriptPubKey)
        if (existingEntity != null && existingEntity.isNotRecyclable()) {
            return false
        }
        save(contract)
        return true
    }

    /**
     * Returns the [ContractEntity] whose `scriptPubKey` matches [scriptPubKey], or `null` if absent.
     *
     * @param scriptPubKey the primary key to look up.
     * @return the matching entity, or `null`.
     */
    @Query("SELECT * FROM contracts WHERE scriptPubKey = :scriptPubKey")
    suspend fun get(scriptPubKey: String): ContractEntity?

    /**
     * Returns all [ContractEntity] rows in the `contracts` table belonging to [walletIds].
     *
     * @param walletIds the wallet identifiers to filter by.
     * @return a list of [ContractEntity] instances for the given wallets, or an empty list.
     */
    @Query(
        "SELECT * FROM contracts " +
            "WHERE " +
            "(walletId IN (:walletIds)) " +
            "AND " +
            "(scriptPubKey IN (:scripts)) " +
            "AND " +
            "(type IN (:contractTypes)) " +
            "AND " +
            "(:state IS NULL OR state = :state)",
    )
    suspend fun getAll(
        walletIds: Array<String>,
        scripts: Array<String>,
        contractTypes: Array<String>,
        state: ContractState?,
    ): List<ContractEntity>

    /**
     * Returns all [ContractEntity] rows in the `contracts` table belonging to [walletId].
     *
     * **Note:** When both [scripts] and [contractTypes] are non-empty, filters combine as an **OR** disjunction
     * (`scriptPubKey IN (:scripts) OR type IN (:contractTypes)`), rather than an intersection.
     *
     * @param walletId the wallet identifier to filter by.
     * @param scripts the array of scriptPubKeys to filter by (combined via OR with [contractTypes]).
     * @param contractTypes the array of contract type identifiers to filter by (combined via OR with [scripts]).
     * @param withScriptsOrTypes `true` if either [scripts] or [contractTypes] is non-empty.
     * @param state optional lifecycle state filter (combined via AND).
     * @return a list of [ContractEntity] instances for the given wallet, or an empty list.
     */
    @Query(
        "SELECT * FROM contracts " +
            "WHERE " +
            "(walletId = :walletId) " +
            "AND " +
            "(" +
            "(:withScriptsOrTypes = false)" +
            "OR" +
            "(scriptPubKey IN (:scripts)) " +
            "OR" +
            "(type IN (:contractTypes))" +
            ") " +
            "AND " +
            "(:state is NULL OR state = :state)",
    )
    suspend fun getAll(
        walletId: String,
        scripts: Array<String>,
        contractTypes: Array<String>,
        withScriptsOrTypes: Boolean,
        state: ContractState?,
    ): List<ContractEntity>

    /**
     * Deletes all rows from the `contracts` table belonging to [walletId].
     *
     * @param walletId the wallet identifier whose contracts should be deleted.
     */
    @Query("DELETE FROM contracts WHERE walletId = :walletId")
    suspend fun deleteAll(walletId: String)

    /**
     * Deletes all rows from the `contracts` table across all wallets.
     */
    @Query("DELETE FROM contracts")
    suspend fun deleteAll()
}
