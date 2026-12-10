package com.arkade.repositories.contracts

import androidx.room.RoomDatabase
import com.arkade.core.bitcoin.Network
import com.arkade.core.contracts.ArkContract
import com.arkade.core.contracts.ArkContractParserImpl
import com.arkade.core.contracts.ContractState
import com.arkade.di.ArkadeDI
import com.arkade.storage.ContractStorage
import com.arkade.storage.db.Database
import com.arkade.storage.db.entities.ContractEntity
import org.koin.core.parameter.parametersOf

/**
 * Room-backed implementation of [ContractRepo].
 *
 * Obtains a [ContractStorage] from the Koin DI container using the provided [databaseBuilder],
 * and delegates persistence operations to it. Contract deserialization on retrieval is handled
 * by [ArkContractParserImpl], which maps stored type strings and additional data back to typed
 * [ArkContract] instances.
 *
 * @param databaseBuilder the Room database builder used to resolve the [ContractStorage] dependency.
 */
class ContractRepoImpl(
    databaseBuilder: RoomDatabase.Builder<Database>,
) : ContractRepo {
    private val storage: ContractStorage = ArkadeDI.arkadeKoin.get { parametersOf(databaseBuilder) }
    private val contractParser: ArkContractParserImpl = ArkadeDI.arkadeKoin.get()

    /**
     * Converts [contract] to a [ContractEntity] and upserts it via [ContractStorage].
     *
     * @param contract the contract to persist.
     * @param state the lifecycle state to record.
     * @param walletId the owning wallet identifier.
     * @param network the network used to derive the contract's `scriptPubKey`.
     */
    override suspend fun save(
        contract: ArkContract,
        state: ContractState,
        network: Network,
        metadata: Map<String, String>?,
    ) {
        val contractEntity = ContractEntity.fromContract(contract, state, network)
        if (!metadata.isNullOrEmpty()) contractEntity.metadata = metadata
        storage.save(contractEntity)
    }

    /**
     * Converts [contract] to a [ContractEntity] and attempts to save it via [ContractStorage.saveRecycled].
     *
     * @param contract The contract to persist.
     * @param state The lifecycle state to record.
     * @param network The network used to derive scriptPubKey.
     * @param metadata Optional metadata map.
     * @return `true` if saved successfully, `false` otherwise.
     */
    override suspend fun saveRecycled(
        contract: ArkContract,
        state: ContractState,
        network: Network,
        metadata: Map<String, String>?,
    ): Boolean {
        val contractEntity = ContractEntity.fromContract(contract, state, network)
        if (!metadata.isNullOrEmpty()) contractEntity.metadata = metadata
        return storage.saveRecycled(contractEntity)
    }

    /**
     * Fetches a single [ContractEntity] by [scriptPubKey] and parses it back to an [ArkContract].
     *
     * @param scriptPubKey the hex-encoded P2TR scriptPubKey identifying the contract.
     * @return the reconstructed [ArkContract].
     * @throws IllegalArgumentException if no contract with the given [scriptPubKey] is found.
     */
    override suspend fun get(scriptPubKey: String): Triple<ArkContract?, ContractState?, Map<String, String>?> {
        val contractEntity = storage.get(scriptPubKey)
        return if (contractEntity != null) {
            Triple(
                contractParser.parse(
                    contractEntity.walletId,
                    contractEntity.type,
                    contractEntity.additionalData,
                ),
                contractEntity.state,
                contractEntity.metadata,
            )
        } else {
            Triple(null, null, null)
        }
    }

    /**
     * Fetches all [ContractEntity] rows for the given wallet and parses each back to an [ArkContract].
     *
     * @param walletIds the identifiers of the wallets whose contracts should be retrieved.
     * @return a non-empty list of contracts for the given wallet.
     * @throws IllegalArgumentException if no contracts are stored for [walletIds].
     */
    override suspend fun getAll(
        walletIds: Array<String>?,
        scripts: Array<String>?,
        contractTypes: Array<String>?,
        state: ContractState?,
    ): List<ArkContract> {
        val walletIds = walletIds ?: emptyArray()
        val scripts = scripts ?: emptyArray()
        val contractTypes = contractTypes ?: emptyArray()
        val contractEntities =
            storage.getAll(
                walletIds,
                scripts,
                contractTypes,
                state,
            )
        return contractEntities.map {
            contractParser.parse(it.walletId, it.type, it.additionalData)
        }
    }

    /**
     * Fetches all [ContractEntity] rows for the given wallet and parses each back to an [ArkContract].
     *
     * @param walletId the identifier of the wallet whose contracts should be retrieved.
     * @return a non-empty list of contracts for the given wallet.
     * @throws IllegalArgumentException if no contracts are stored for [walletId].
     */
    override suspend fun getAll(
        walletId: String,
        scripts: Array<String>?,
        contractTypes: Array<String>?,
        state: ContractState?,
    ): List<ArkContract> {
        val contractEntities =
            storage.getAll(
                walletId,
                scripts,
                contractTypes,
                state,
            )
        return contractEntities.map {
            contractParser.parse(it.walletId, it.type, it.additionalData)
        }
    }

    /**
     * Fetches raw [ContractEntity] records for [walletId], filtered by optional scripts, types, and state.
     */
    override suspend fun getAllEntities(
        walletId: String,
        scripts: Array<String>?,
        contractTypes: Array<String>?,
        state: ContractState?,
    ): List<ContractEntity> = storage.getAll(walletId, scripts, contractTypes, state)

    /**
     * Deletes all [ContractEntity] rows for the given wallet from storage.
     *
     * @param walletId the identifier of the wallet whose contracts should be deleted.
     */
    override suspend fun deleteAll(walletId: String) = storage.deleteAll(walletId)

    /**
     * Deletes all [ContractEntity] rows across all wallets from storage.
     */
    override suspend fun deleteAll() = storage.deleteAll()
}
