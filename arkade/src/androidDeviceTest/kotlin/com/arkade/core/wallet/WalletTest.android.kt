package com.arkade.core.wallet

import kotlin.test.Test

actual abstract class WalletTest actual constructor() : com.arkade.Test() {
    /**
     * Verifies that creating a wallet succeeds and the created wallet is persisted and retrievable.
     */
    @Test
    actual abstract fun should_create_wallet_successfully()

    /**
     * Verifies that loading additional wallets succeeds and yields the expected results.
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
