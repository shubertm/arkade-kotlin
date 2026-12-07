package com.arkade.storage

import androidx.room.RoomDatabase
import com.arkade.core.contracts.ContractState
import com.arkade.di.ArkadeDI
import com.arkade.storage.db.Database
import com.arkade.storage.db.entities.ContractEntity
import com.arkade.utils.Log
import com.arkade.utils.warning
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.koin.core.parameter.parametersOf

/**
 * Room-backed implementation of [ContractStorage].
 *
 * Resolves a [Database] instance from the Koin DI container using the provided [databaseBuilder],
 * then delegates all storage operations to [ContractDao].
 *
 * @param databaseBuilder the Room database builder used to obtain the [Database] singleton.
 */
class ContractStorageImpl(
    databaseBuilder: RoomDatabase.Builder<Database>,
) : ContractStorage {
    private val db = ArkadeDI.arkadeKoin.get<Database> { parametersOf(databaseBuilder) }
    private val contractDao = db.contractDao()
    private val mutex = Mutex()

    override suspend fun save(contract: ContractEntity) =
        mutex.withLock {
            val existingEntity = contractDao.get(contract.scriptPubKey)
            if (existingEntity != null && existingEntity.isNotRecyclable()) {
                Log.warning(LOG_TAG, "Cannot persist existing contract: script is unrecyclable")
                return@withLock
            }
            contractDao.save(contract)
        }

    override suspend fun get(scriptPubKey: String): ContractEntity? = contractDao.get(scriptPubKey)

    override suspend fun getAll(
        walletIds: Array<String>,
        scripts: Array<String>,
        contractTypes: Array<String>,
        state: ContractState?,
    ): List<ContractEntity> =
        contractDao.getAll(
            walletIds,
            scripts,
            contractTypes,
            state,
        )

    override suspend fun getAll(
        walletId: String,
        scripts: Array<String>?,
        contractTypes: Array<String>?,
        state: ContractState?,
    ): List<ContractEntity> =
        mutex.withLock {
            val withScriptsOrTypes = scripts?.isNotEmpty() == true || contractTypes?.isNotEmpty() == true
            val scripts = scripts ?: emptyArray()
            val contractTypes = contractTypes ?: emptyArray()
            contractDao.getAll(
                walletId,
                scripts,
                contractTypes,
                withScriptsOrTypes,
                state,
            )
        }

    override suspend fun deleteAll(walletId: String) = contractDao.deleteAll(walletId)

    override suspend fun deleteAll() = contractDao.deleteAll()

    companion object {
        private const val LOG_TAG = "ContractStorageImpl"
    }
}
