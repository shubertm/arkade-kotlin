package com.arkade.repositories.wallet

import com.arkade.core.ArkServerInfo
import com.arkade.core.bitcoin.Network
import com.arkade.core.contracts.ArkContract
import com.arkade.core.contracts.ContractState
import com.arkade.core.vtxos.Vtxo
import com.arkade.core.wallet.Wallet
import com.arkade.core.wallet.WalletIntentManager
import com.arkade.repositories.contracts.ContractRepo
import com.arkade.repositories.vtxos.VtxoRepo
import com.arkade.storage.db.entities.ContractEntity
import fr.acinq.bitcoin.OutPoint

interface WalletRepo : WalletIntentManager {
    val vtxoRepo: VtxoRepo

    /** The [ContractRepo] used by this wallet repository for contract persistence operations. */
    val contractRepo: ContractRepo

    /**
     * Persists the given wallet in the repository.
     *
     * @param wallet The wallet to persist. Implementations should store the wallet
     * so it can be retrieved later.
     */
    suspend fun saveWallet(wallet: Wallet)

    /**
     * Retrieve a wallet by its string identifier.
     *
     * @param id The wallet's unique identifier.
     * @return The [Wallet] with the given identifier if it exists, `null` otherwise.
     */
    suspend fun loadWalletById(
        id: String,
        serverInfo: ArkServerInfo,
    ): Wallet?

    /**
     * Retrieve a wallet by its `fingerprint`.
     *
     * @param fingerprint The wallet's fingerprint.
     * @return The [Wallet] with the given `fingerprint` if it exists, `null` otherwise.
     */
    suspend fun loadWalletByFingerprint(
        fingerprint: String,
        serverInfo: ArkServerInfo,
    ): Wallet?

    /**
     * Loads all wallets available in the repository.
     *
     * @return A list of [Wallet] objects; empty if no wallets are found.
     */
    suspend fun loadWallets(serverInfo: ArkServerInfo): List<Wallet>

    /**
     * Deletes the wallet identified by the given `id`.
     *
     * @param id The string identifier of the wallet to remove.
     */
    suspend fun deleteWallet(id: String)

    /**
     * Updates an existing wallet using the data in the provided [Wallet].
     *
     * @param wallet [Wallet] containing updated values; its identifier is used to locate the
     * existing record to modify.
     */
    suspend fun updateWallet(wallet: Wallet)

    suspend fun saveVtxo(vtxo: Vtxo.Data)

    suspend fun getVtxos(
        outpoints: Array<OutPoint>? = null,
        includeSpent: Boolean? = null,
    ): List<Vtxo.Data>

    suspend fun saveVtxos(
        address: String,
        vtxos: List<Vtxo>,
    )

    suspend fun deleteVtxos()

    /**
     * Persists an [ArkContract] for the given wallet.
     *
     * @param contract the contract to persist.
     * @param state the [ContractState] to associate with this contract.
     * @param walletId the identifier of the wallet that owns the contract.
     * @param network the Bitcoin network used to derive the contract's `scriptPubKey`.
     */
    suspend fun saveContract(
        contract: ArkContract,
        state: ContractState,
        network: Network,
        metadata: Map<String, String>? = null,
    )

    /**
     * Persists an [ArkContract] with a recycled descriptor/script if eligible.
     *
     * @param contract The contract to persist.
     * @param state The target [ContractState].
     * @param network The Bitcoin network used to derive scriptPubKey.
     * @param metadata Optional metadata map.
     * @return `true` if saved successfully, `false` otherwise.
     */
    suspend fun saveRecycledContract(
        contract: ArkContract,
        state: ContractState,
        network: Network,
        metadata: Map<String, String>? = null,
    ): Boolean

    /**
     * Retrieves a single [ArkContract] by its P2TR `scriptPubKey`.
     *
     * @param scriptPubKey the hex-encoded scriptPubKey that identifies the contract.
     * @return the [ArkContract] matching the given [scriptPubKey].
     * @throws IllegalArgumentException if no contract with the given [scriptPubKey] exists.
     */
    suspend fun getContract(scriptPubKey: String): Triple<ArkContract?, ContractState?, Map<String, String>?>

    /**
     * Retrieves all [ArkContract] instances belonging to the specified wallets.
     *
     * **Note:** When both [scripts] and [contractTypes] filters are non-empty, they combine as an **OR** disjunction.
     *
     * @param walletIds the identifiers of the wallets whose contracts should be retrieved.
     * @param scripts Optional filter array for scriptPubKeys (combined via OR with [contractTypes]).
     * @param contractTypes Optional filter array for contract type identifiers (combined via OR with [scripts]).
     * @param state Optional filter for lifecycle state (combined via AND).
     * @return a list of contracts associated with the given [walletIds].
     */
    suspend fun getContracts(
        walletIds: Array<String>? = null,
        scripts: Array<String>? = null,
        contractTypes: Array<String>? = null,
        state: ContractState? = null,
    ): List<ArkContract>

    /**
     * Retrieves all [ArkContract] instances belonging to the specified wallet.
     *
     * **Note:** When both [scripts] and [contractTypes] filters are non-empty, they combine as an **OR** disjunction
     * (matching contracts with either a script in [scripts] OR a contract type in [contractTypes]), rather than an intersection.
     *
     * @param walletId the identifier of the wallet whose contracts should be retrieved.
     * @param scripts Optional filter array for scriptPubKeys (combined via OR with [contractTypes]).
     * @param contractTypes Optional filter array for contract type identifiers (combined via OR with [scripts]).
     * @param state Optional filter for lifecycle state (combined via AND).
     * @return a list of contracts associated with the given [walletId] matching the filters.
     */
    suspend fun getContracts(
        walletId: String,
        scripts: Array<String>? = null,
        contractTypes: Array<String>? = null,
        state: ContractState? = null,
    ): List<ArkContract>

    /**
     * Retrieves raw [ContractEntity] rows for [walletId], filtered by optional scripts, types, and state.
     *
     * **Note:** When both [scripts] and [contractTypes] filters are non-empty, they combine as an **OR** disjunction.
     *
     * @param walletId The wallet identifier.
     * @param scripts Optional filter array for scriptPubKeys (combined via OR with [contractTypes]).
     * @param contractTypes Optional filter array for contract type identifiers (combined via OR with [scripts]).
     * @param state Optional filter for lifecycle state (combined via AND).
     * @return List of matching [ContractEntity] instances.
     */
    suspend fun getContractEntities(
        walletId: String,
        scripts: Array<String>? = null,
        contractTypes: Array<String>? = null,
        state: ContractState? = null,
    ): List<ContractEntity>

    /**
     * Deletes all [ArkContract] instances belonging to the specified wallet.
     *
     * @param walletId the identifier of the wallet whose contracts should be deleted.
     */
    suspend fun deleteContracts(walletId: String)

    /**
     * Deletes all [ArkContract] instances across all wallets.
     */
    suspend fun deleteContracts()
}
