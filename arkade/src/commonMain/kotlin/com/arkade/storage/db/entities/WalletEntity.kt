package com.arkade.storage.db.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.arkade.core.ArkServerInfo
import com.arkade.core.bitcoin.Network
import com.arkade.core.wallet.Wallet
import com.arkade.core.wallet.WalletImpl
import com.arkade.repositories.wallet.WalletRepo
import com.arkade.utils.Log
import com.arkade.utils.error

@Entity(
    "wallets",
    indices = [Index("fingerprint", unique = true)],
)
data class WalletEntity(
    @PrimaryKey
    val id: String,
    val secret: String,
    val destination: String?,
    val type: Wallet.Type,
    val fingerprint: String?,
    val accountDescriptor: String,
    val lastUsedIndex: Int,
    val network: Network,
) {
    /**
     * Constructs a [Wallet] instance from this entity using the provided repository.
     *
     * @param repo Repository used by the created [Wallet] for persistence and operations.
     * @return A [Wallet] initialized with this entity's `id`, `secret`, `destination`, `type`,
     * `accountDescriptor`, `lastUsedIndex`, and `network`.
     */
    fun toWallet(
        serverInfo: ArkServerInfo,
        repo: WalletRepo,
    ): Wallet? {
        if (network != serverInfo.network) {
            Log.error(LOG_TAG, "Failed to load wallet $id: Cannot load $network wallet on ${serverInfo.network}")
            return null
        }
        return WalletImpl(repo, id, secret, destination, type, accountDescriptor, lastUsedIndex, serverInfo)
    }

    companion object {
        private const val LOG_TAG = "WalletEntity"
    }
}
