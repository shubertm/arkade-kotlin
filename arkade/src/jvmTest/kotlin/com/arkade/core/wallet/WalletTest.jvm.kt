package com.arkade.core.wallet

import kotlin.test.Test

actual abstract class WalletTest actual constructor() : com.arkade.Test() {
    /**
     * Verifies that a wallet can be created successfully and persisted in the test database.
     *
     * Expected outcome: a new wallet is created, stored in `testDb`, and can be retrieved with the
     * expected properties.
     */
    @Test
    actual abstract fun should_create_wallet_successfully()

    /**
     * Ensures that additional wallets can be retrieved from the test database.
     *
     * Implementations should verify that requesting more wallets returns the next set of wallet
     * records and that previously loaded wallets remain available and correctly ordered.
     */
    @Test
    actual abstract fun should_load_more_wallets_successfully()

    @Test
    actual abstract fun should_store_and_retrieve_valid_vtxo_data_successfully()

    @Test
    actual abstract fun should_store_and_retrieve_valid_ark_contracts_successfully()

    @Test
    actual abstract fun should_store_and_retrieve_valid_ark_intents_successfully()

    @org.junit.Test
    actual abstract fun should_not_load_wallet_on_a_different_network()
}
