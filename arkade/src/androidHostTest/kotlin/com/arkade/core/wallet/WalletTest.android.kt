package com.arkade.core.wallet

import kotlin.test.Test

actual abstract class WalletTest actual constructor() : com.arkade.Test() {
    /**
     * Verifies that a wallet can be created successfully and stored in the test database.
     *
     * Implementations should assert that the created wallet meets expected properties and is
     * persisted, so it can be retrieved by subsequent operations.
     */
    @Test
    actual abstract fun should_create_wallet_successfully()

    /**
     * Verifies that additional wallets can be loaded successfully.
     *
     * Implementations must assert that requesting more wallet entries returns the expected results
     * and updates any pagination or in-memory state accordingly.
     */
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
