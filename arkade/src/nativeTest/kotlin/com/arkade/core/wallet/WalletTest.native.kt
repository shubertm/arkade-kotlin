package com.arkade.core.wallet

import androidx.room.RoomDatabase
import com.arkade.storage.db.Database
import com.arkade.storage.db.initializeTestDatabaseBuilder
import kotlin.test.Test

actual abstract class WalletTest actual constructor() : com.arkade.Test() {
    @Test
    actual abstract fun should_create_wallet_successfully()

    @Test
    actual abstract fun should_load_more_wallets_successfully()

    @Test
    actual abstract fun should_store_and_retrieve_valid_vtxo_data_successfully()

    @Test
    actual abstract fun should_store_and_retrieve_valid_ark_contracts_successfully()

    @Test
    actual abstract fun should_store_and_retrieve_valid_ark_intents_successfully()

    @Test
    actual abstract fun should_not_load_wallet_on_a_different_network()
}
