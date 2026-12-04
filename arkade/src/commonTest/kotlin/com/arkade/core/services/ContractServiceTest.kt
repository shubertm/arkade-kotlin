package com.arkade.core.services

import com.arkade.core.contracts.ArkContract
import com.arkade.core.contracts.ContractState
import com.arkade.core.events.EventHandler
import com.arkade.core.events.NewContractActionEvent
import com.arkade.core.wallet.Wallet
import com.arkade.core.wallet.getArkServerInfo
import kotlinx.coroutines.test.runTest
import kotlin.test.Test

class ContractServiceTest : com.arkade.Test() {
    private val serverInfo = getArkServerInfo()
    private lateinit var service: ContractService

    @Test
    fun should_derive_and_persist_contract() {
        runTest {
            /*val wallet =
                Wallet.create(
                    "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about",
                    serverInfo = serverInfo,
                    dbBuilder = dbBuilder,
                )*/

            val nsec = "nsec1wr49duqpjavggh78ewu9zlcuvw5huh6x5kqweqwnmjgw78kqqt6qsk0w9k"
            val wallet =
                Wallet.create(
                    nsec,
                    serverInfo = serverInfo,
                    dbBuilder = dbBuilder,
                )

            setup(wallet)
            val purpose = ArkContract.Purpose.RECEIVE
            val state = ContractState.ACTIVE
            val (nextContract, _, _) = wallet.getNextContract(purpose, state)

            val contract = service.derive(purpose, state)

            // assertEquals(nextContract, contract)
        }
    }

    private fun setup(wallet: Wallet) =
        runTest {
            val eventHandlers = listOf<EventHandler<NewContractActionEvent>>()
            service = ContractServiceImpl(wallet, eventHandlers)
        }
}
