package com.arkade.core.services

import com.arkade.core.contracts.ArkContract
import com.arkade.core.contracts.ArkContract.Purpose
import com.arkade.core.contracts.ArkPaymentContract
import com.arkade.core.contracts.ContractState
import com.arkade.core.contracts.VHTLCContract
import com.arkade.core.events.EventHandler
import com.arkade.core.events.NewContractActionEvent
import com.arkade.core.secureRandom
import com.arkade.core.taproot.pubKeyFromTaprootDescriptor
import com.arkade.core.taproot.taprootDescriptor
import com.arkade.core.toBlockHeight
import com.arkade.core.wallet.Wallet
import com.arkade.core.wallet.getArkServerInfo
import com.arkade.di.ArkadeDI
import com.arkade.storage.db.Database
import fr.acinq.bitcoin.ByteVector32
import fr.acinq.bitcoin.XonlyPublicKey
import io.ktor.util.sha256
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.koin.core.parameter.parametersOf
import kotlin.contracts.contract
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ContractServiceTest : com.arkade.Test() {
    private val serverInfo = getArkServerInfo()

    @Test
    fun should_derive_and_persist_contract_successfully() {
        runTest {
            val (singleKeyWallet, hdWallet) = setupWallets()

            var service = setup(singleKeyWallet)
            val purpose = Purpose.RECEIVE
            val state = ContractState.ACTIVE

            val contractFromSingleKeyWallet = service.derive(purpose, state)

            val storedContractFromSingleKeyWallet = singleKeyWallet.getContracts()[0]

            assertEquals(contractFromSingleKeyWallet.toString(), storedContractFromSingleKeyWallet.toString())

            service = setup(hdWallet)

            val contractFromHDWallet = service.derive(purpose, state)

            val storedContractFromHDWallet = hdWallet.getContracts()[0]

            assertEquals(contractFromHDWallet.toString(), storedContractFromHDWallet.toString())
        }
    }

    @Test
    fun should_import_contract_successfully() {
        runTest {
            val (singleKeyWallet, hdWallet) = setupWallets()

            var service = setup(singleKeyWallet)

            val contractFromSingleKeyWallet =
                ArkPaymentContract(
                    singleKeyWallet.id,
                    serverInfo.signerPubKey.taprootDescriptor(),
                    singleKeyWallet.addressProvider.getNextSigningDescriptor(),
                    serverInfo.unilateralExitDelay.inWholeSeconds.toBlockHeight(),
                )
            service.import(contractFromSingleKeyWallet, ContractState.ACTIVE)

            val storedContractFromSingleKeyWallet = singleKeyWallet.getContracts()[0]

            assertEquals(contractFromSingleKeyWallet.toString(), storedContractFromSingleKeyWallet.toString())

            service = setup(hdWallet)

            val contractFromHDWallet =
                ArkPaymentContract(
                    hdWallet.id,
                    serverInfo.signerPubKey.taprootDescriptor(),
                    hdWallet.addressProvider.getNextSigningDescriptor(),
                    serverInfo.unilateralExitDelay.inWholeSeconds.toBlockHeight(),
                )

            service.import(contractFromHDWallet, ContractState.ACTIVE)

            val storedContractFromHDWallet = hdWallet.getContracts()[0]

            assertEquals(storedContractFromHDWallet.toString(), contractFromHDWallet.toString())
        }
    }

    @Test
    fun should_derive_contract_without_metadata_loss() {
        runTest {
            val (wallet, _) = setupWallets()

            val service = setup(wallet)

            val metadata =
                mapOf(
                    "source" to "test",
                    "tag" to "unit-test",
                )

            service.derive(Purpose.RECEIVE, metadata = metadata)

            val storedContract = wallet.getContractEntities()[0]

            assertEquals("test", storedContract.metadata["source"])
            assertEquals("unit-test", storedContract.metadata["tag"])
        }
    }

    @Test
    fun should_derive_and_persist_send_to_self_contract_from_input_contracts() {
        runTest {
            val (senderWallet, receiverWallet) = setupWallets()

            val serverDescriptor = serverInfo.signerPubKey.taprootDescriptor()
            val unilateralExitDelay = serverInfo.unilateralExitDelay.inWholeSeconds.toBlockHeight()
            val senderDescriptor = senderWallet.addressProvider.getNextSigningDescriptor()
            val receiverDescriptor = receiverWallet.addressProvider.getNextSigningDescriptor()
            val contracts =
                listOf(
                    ArkPaymentContract(senderWallet.id, serverDescriptor, senderDescriptor, unilateralExitDelay) to ContractState.INACTIVE,
                    ArkPaymentContract(
                        senderWallet.id,
                        serverDescriptor,
                        receiverDescriptor,
                        unilateralExitDelay,
                    ) to ContractState.INACTIVE,
                    VHTLCContract(
                        senderWallet.id,
                        serverDescriptor,
                        senderDescriptor,
                        receiverDescriptor,
                        sha256(secureRandom()),
                        unilateralExitDelay,
                        unilateralExitDelay,
                        unilateralExitDelay,
                        unilateralExitDelay,
                    ) to ContractState.INACTIVE,
                )

            var service = setup(senderWallet)

            contracts.forEach { (contract, state) ->
                senderWallet.saveContract(contract, state)
            }

            // Assert that the receiver can derive a contract from another wallet they own
            val senderContract = service.derive(Purpose.SEND_TO_SELF, contracts.map { it.first })

            val senderFilterScripts = arrayOf(senderContract.getScriptPubKey(serverInfo.network))

            val storedSenderContract = senderWallet.getContracts(senderFilterScripts)[0]

            val actualSenderDescriptor = (storedSenderContract as ArkPaymentContract).userDescriptor

            assertEquals(senderDescriptor, actualSenderDescriptor)
            assertEquals(senderContract.toString(), storedSenderContract.toString())

            // Assert that the sender can derive a contract from another wallet they own
            service = setup(receiverWallet)

            contracts.forEach { (contract, state) ->
                receiverWallet.saveContract(contract, state)
            }

            val receiverContract = service.derive(Purpose.SEND_TO_SELF, contracts.map { it.first })

            val receiverFilterScripts = arrayOf(receiverContract.getScriptPubKey(serverInfo.network))

            val storedReceiverContract = receiverWallet.getContracts(receiverFilterScripts)[0]

            val actualReceiverDescriptor = (storedReceiverContract as ArkPaymentContract).userDescriptor

            assertEquals(receiverDescriptor, actualReceiverDescriptor)
            assertEquals(receiverContract.toString(), storedReceiverContract.toString())
        }
    }

    @Test
    fun should_return_derived_contract_without_metadata_with_no_metadata() {
        runTest {
            val (wallet, _) = setupWallets()
            val service = setup(wallet)

            service.derive(Purpose.RECEIVE)

            val storedContract = wallet.getContractEntities()[0]

            assertTrue(storedContract.metadata.isEmpty())
        }
    }

    @Test
    fun should_throw_on_import_mismatching_server_key_contract() {
        runTest {
            val (wallet, _) = setupWallets()
            val service = setup(wallet)

            val differentServerDescriptor =
                XonlyPublicKey(
                    ByteVector32.fromValidHex("030192e796452d6df9697c280542e1560557bcf79a347d925895043136225c7cb4"),
                ).taprootDescriptor()
            val contract =
                ArkPaymentContract(
                    wallet.id,
                    differentServerDescriptor,
                    wallet.addressProvider.getNextSigningDescriptor(),
                    serverInfo.unilateralExitDelay.inWholeSeconds.toBlockHeight(),
                )

            assertFailsWith<UnsupportedOperationException> {
                service.import(contract)
            }
        }
    }

    // VHTLC can share its sender/receiver descriptors with an active payment contract,
    // the derived script can mark an active payment contract inactive without any knowledge.
    @Test
    fun should_get_next_descriptor_after_derived_script_is_non_recyclable() {
        runTest {
            val (_, wallet) = setupWallets()

            val serverDescriptor = serverInfo.signerPubKey.taprootDescriptor()
            val unilateralExitDelay = serverInfo.unilateralExitDelay.inWholeSeconds.toBlockHeight()
            val senderDescriptor = wallet.addressProvider.getNextSigningDescriptor()
            val receiverDescriptor = wallet.addressProvider.getNextSigningDescriptor()

            val contracts =
                listOf(
                    ArkPaymentContract(
                        wallet.id,
                        serverDescriptor,
                        receiverDescriptor,
                        unilateralExitDelay,
                    ) to ContractState.ACTIVE,
                    VHTLCContract(
                        wallet.id,
                        serverDescriptor,
                        senderDescriptor,
                        receiverDescriptor,
                        sha256(secureRandom()),
                        unilateralExitDelay,
                        unilateralExitDelay,
                        unilateralExitDelay,
                        unilateralExitDelay,
                    ) to ContractState.INACTIVE,
                )

            val service = setup(wallet)

            contracts.forEach { (contract, state) ->
                wallet.saveContract(contract, state)
            }

            val contract = service.derive(Purpose.SEND_TO_SELF, contracts.map { it.first })

            assertEquals(
                pubKeyFromTaprootDescriptor(receiverDescriptor.replaceAfterLast("/", "3)")),
                pubKeyFromTaprootDescriptor((contract as ArkPaymentContract).userDescriptor),
            )
        }
    }

    @Test
    fun should_not_overwrite_concurrently_imported_contract_with_derive() {
        runTest {
            val (_, hdWallet) = setupWallets()
            val service = setup(hdWallet)
            val service1 = setup(hdWallet)
            withContext(Dispatchers.Default) {
                repeat(30) {
                    val contract =
                        ArkPaymentContract(
                            hdWallet.id,
                            serverInfo.signerPubKey.taprootDescriptor(),
                            hdWallet.addressProvider.getNextSigningDescriptor(),
                            serverInfo.unilateralExitDelay.inWholeSeconds.toBlockHeight(),
                        )

                    val importJob =
                        async {
                            service.import(contract, ContractState.ACTIVE)
                        }
                    val deriveJob =
                        async {
                            service1.derive(
                                Purpose.SEND_TO_SELF,
                                listOf(contract),
                                ContractState.AWAITING_FUNDS_BEFORE_DEACTIVATE,
                            )
                        }

                    val (_, derivedContract) = awaitAll(importJob, deriveJob)

                    val storedContracts = hdWallet.getContractEntities()

                    val network = serverInfo.network
                    val inputContractScript = contract.getScriptPubKey(network)
                    val derivedContractScript =
                        (derivedContract as ArkContract).getScriptPubKey(network)

                    val storedDerivedContract =
                        storedContracts.single { it.scriptPubKey == derivedContractScript }
                    val storedImportedContract =
                        storedContracts.single {
                            it.scriptPubKey == inputContractScript
                        }

                    assertEquals(
                        ContractState.ACTIVE,
                        storedImportedContract.state,
                    )

                    if (derivedContractScript != inputContractScript) {
                        assertEquals(
                            ContractState.AWAITING_FUNDS_BEFORE_DEACTIVATE,
                            storedDerivedContract.state,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun should_not_overwrite_sync_imported_contract_with_derive() {
        runTest {
            val (_, hdWallet) = setupWallets()
            val service = setup(hdWallet)
            val service1 = setup(hdWallet)
            val contract =
                ArkPaymentContract(
                    hdWallet.id,
                    serverInfo.signerPubKey.taprootDescriptor(),
                    hdWallet.addressProvider.getNextSigningDescriptor(),
                    serverInfo.unilateralExitDelay.inWholeSeconds.toBlockHeight(),
                )

            service.import(contract, ContractState.ACTIVE)
            val derivedContract =
                service1.derive(
                    Purpose.SEND_TO_SELF,
                    listOf(contract),
                    ContractState.AWAITING_FUNDS_BEFORE_DEACTIVATE,
                )

            val storedContracts = hdWallet.getContractEntities()

            val network = serverInfo.network
            val inputContractScript = contract.getScriptPubKey(network)
            val derivedContractScript = derivedContract.getScriptPubKey(network)

            val storedDerivedContract =
                storedContracts.single { it.scriptPubKey == derivedContractScript }
            val storedImportedContract =
                storedContracts.single {
                    it.scriptPubKey == inputContractScript
                }

            assertNotEquals(inputContractScript, derivedContractScript)

            assertEquals(
                ContractState.ACTIVE,
                storedImportedContract.state,
            )

            assertEquals(
                ContractState.AWAITING_FUNDS_BEFORE_DEACTIVATE,
                storedDerivedContract.state,
            )
        }
    }

    @Test
    fun should_not_overwrite_imported_contract_soon_after_selection_with_derive() {
        runTest {
            val (_, hdWallet) = setupWallets()
            val service = setup(hdWallet)

            val contract =
                ArkPaymentContract(
                    hdWallet.id,
                    serverInfo.signerPubKey.taprootDescriptor(),
                    hdWallet.addressProvider.getNextSigningDescriptor(),
                    serverInfo.unilateralExitDelay.inWholeSeconds.toBlockHeight(),
                )

            val (nextContract, newState, meta) =
                hdWallet.getNextContract(
                    Purpose.SEND_TO_SELF,
                    ContractState.AWAITING_FUNDS_BEFORE_DEACTIVATE,
                    listOf(contract),
                )

            service.import(contract, ContractState.ACTIVE)

            assertFalse(hdWallet.trySaveRecycledContract(nextContract, newState, meta))

            val inputContractScript = contract.getScriptPubKey(serverInfo.network)
            val importedContract = hdWallet.getContractEntities().single { it.scriptPubKey == inputContractScript }

            assertEquals(ContractState.ACTIVE, importedContract.state)

            val derivedContract =
                service.derive(
                    Purpose.SEND_TO_SELF,
                    listOf(contract),
                    ContractState.AWAITING_FUNDS_BEFORE_DEACTIVATE,
                )

            assertNotEquals(inputContractScript, derivedContract.getScriptPubKey(serverInfo.network))
        }
    }

    private suspend fun setupWallets(): Pair<Wallet, Wallet> {
        val singleKeyWallet =
            Wallet.create(
                "nsec1wr49duqpjavggh78ewu9zlcuvw5huh6x5kqweqwnmjgw78kqqt6qsk0w9k",
                serverInfo = serverInfo,
                dbBuilder = dbBuilder,
            )
        val hdWallet =
            Wallet.create(
                "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about",
                serverInfo = serverInfo,
                dbBuilder = dbBuilder,
            )
        return singleKeyWallet to hdWallet
    }

    private suspend fun setup(wallet: Wallet): ContractService {
        val db: Database = ArkadeDI.arkadeKoin.get { parametersOf(dbBuilder) }
        db.contractDao().deleteAll()

        val eventHandlers = listOf<EventHandler<NewContractActionEvent>>()
        return ContractServiceImpl(wallet, eventHandlers)
    }
}
