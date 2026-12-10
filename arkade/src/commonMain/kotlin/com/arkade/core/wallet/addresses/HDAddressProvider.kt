package com.arkade.core.wallet.addresses

import com.arkade.core.ArkServerInfo
import com.arkade.core.bitcoin.Network
import com.arkade.core.contracts.ArkBoardingContract
import com.arkade.core.contracts.ArkContract
import com.arkade.core.contracts.ArkPaymentContract
import com.arkade.core.contracts.ContractState
import com.arkade.core.contracts.UnknownArkContract
import com.arkade.core.contracts.VHTLCContract
import com.arkade.core.taproot.taprootDescriptor
import com.arkade.core.toBlockHeight
import com.arkade.core.wallet.Wallet
import com.arkade.storage.db.entities.ContractEntity
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * [AddressProvider] for HD (hierarchical deterministic) wallets.
 *
 * Derives per-index descriptors from a wildcard account descriptor (containing `/‍*`) by
 * substituting the wildcard with a concrete child index. The last used index is tracked
 * externally via [getLastUsedIndex] and [updateLastUsedIndex], and access to it is
 * serialized with a [Mutex] to avoid concurrent callers deriving the same index.
 *
 * @param accountDescriptor The wildcard account descriptor (e.g. containing <code>&#47;*</code>) used to
 * derive per-index descriptors.
 * @param getLastUsedIndex Supplies the current last-used index.
 * @param updateLastUsedIndex Persists a new last-used index; defaults to a no-op.
 */
class HDAddressProvider(
    private val serverInfo: ArkServerInfo,
    private val wallet: Wallet,
    private val accountDescriptor: String,
    private val getLastUsedIndex: () -> Int,
    private val updateLastUsedIndex: suspend (Int) -> Boolean,
) : AddressProvider {
    private val mutex = Mutex()

    /**
     * Atomically increments the last used index and returns the descriptor derived from the
     * new index.
     *
     * @return The descriptor for the newly reserved index.
     */
    override suspend fun getNextSigningDescriptor(): String =
        mutex.withLock {
            val newIndex = getLastUsedIndex() + 1
            if (updateLastUsedIndex(newIndex)) {
                getNextDescriptorFromIndex(accountDescriptor, newIndex)
            } else {
                throw IllegalStateException("Cannot create next descriptor, failed to update last used index")
            }
        }

    /**
     * Checks whether [descriptor] matches the descriptor derived from the index encoded in
     * its suffix.
     *
     * @param descriptor The descriptor to check, expected to end with `/<index>)`.
     * @return `true` if the parsed index derives a descriptor equal to [descriptor],
     * `false` if it doesn't match or the index can't be parsed.
     */
    override suspend fun isOurDescriptor(descriptor: String): Boolean {
        val index =
            descriptor
                .substringAfterLast("/")
                .substringBefore(")")
                .toIntOrNull() ?: return false
        val expectedDescriptor = getNextDescriptorFromIndex(accountDescriptor, index)
        return descriptor == expectedDescriptor
    }

    /**
     * Derives the next [ArkContract] for the specified [purpose], [state], and optional [inputContracts].
     *
     * For [ArkContract.Purpose.BOARDING], derives a new boarding contract using a fresh signing descriptor by advancing the HD index.
     * For [ArkContract.Purpose.SEND_TO_SELF], attempts to recycle an existing signing descriptor from [inputContracts] by evaluating descriptor
     * ownership ([isOurDescriptor]) and scriptPubKey recyclability in storage ([isNotRecyclable]); it does not check whether inputs have spendable funds.
     * An owned input contract absent from storage (or in an inactive state) can be selected, while a stored ACTIVE or AWAITING_FUNDS contract is rejected.
     * If no eligible recyclable descriptor is found, derives a contract with a fresh signing descriptor by advancing the HD index.
     *
     * @param purpose The contract purpose.
     * @param state The target contract state (ignored for [ArkContract.Purpose.SEND_TO_SELF], which returns [ContractState.INACTIVE] when recycling an eligible descriptor or [ContractState.AWAITING_FUNDS_BEFORE_DEACTIVATE] when allocating a new descriptor index).
     * @param inputContracts Candidate input contracts for descriptor recycling.
     * @return A [Triple] containing the derived contract, the provider-selected [ContractState], and optional metadata.
     */
    override suspend fun getNextContract(
        purpose: ArkContract.Purpose,
        state: ContractState,
        inputContracts: List<ArkContract>?,
    ): Triple<ArkContract, ContractState, Map<String, String>?> {
        val serverDescriptor = serverInfo.signerPubKey.taprootDescriptor()

        val (contract, state) =
            when (purpose) {
                ArkContract.Purpose.BOARDING -> {
                    val signingDescriptor = getNextSigningDescriptor()
                    ArkBoardingContract(
                        wallet.id,
                        serverDescriptor,
                        signingDescriptor,
                        serverInfo.boardingExitDelay.inWholeSeconds.toBlockHeight(),
                    ) to state
                }
                ArkContract.Purpose.SEND_TO_SELF -> sendToSelfContract(inputContracts)
                else -> {
                    val signingDescriptor = getNextSigningDescriptor()
                    ArkPaymentContract(
                        wallet.id,
                        serverDescriptor,
                        signingDescriptor,
                        serverInfo.unilateralExitDelay.inWholeSeconds.toBlockHeight(),
                    ) to state
                }
            }
        var metadata: Map<String, String>? = null
        if (contract is UnknownArkContract) {
            metadata = mapOf("Source" to "sweep-destination")
        }
        return Triple(contract, state, metadata)
    }

    /**
     * Derives the descriptor for a given index by replacing the wildcard `/‍*` in
     * [accountDescriptor] with `/<index>`.
     *
     * @param accountDescriptor The wildcard account descriptor.
     * @param index The child index to substitute for the wildcard.
     * @return The descriptor for [index].
     */
    private fun getNextDescriptorFromIndex(
        accountDescriptor: String,
        index: Int,
    ): String = accountDescriptor.replace("/*", "/$index")

    /**
     * Derives a send-to-self payment contract, recycling an existing descriptor from [inputContracts] when eligible.
     */
    private suspend fun sendToSelfContract(inputContracts: List<ArkContract>?): Pair<ArkContract, ContractState> {
        val serverDescriptor = serverInfo.signerPubKey.taprootDescriptor()
        val unilateralExitDelay = serverInfo.unilateralExitDelay.inWholeSeconds.toBlockHeight()
        val recycledDescriptor = tryGetRecyclableDescriptor(inputContracts, serverInfo.network)

        return if (recycledDescriptor != null) {
            val contract =
                ArkPaymentContract(
                    wallet.id,
                    serverDescriptor,
                    recycledDescriptor,
                    unilateralExitDelay,
                )

            val script = contract.getScriptPubKey(serverInfo.network)
            val storedContracts = wallet.getContractEntities()

            if (isNotRecyclable(script, storedContracts)) {
                return ArkPaymentContract(
                    wallet.id,
                    serverDescriptor,
                    getNextSigningDescriptor(),
                    unilateralExitDelay,
                ) to ContractState.AWAITING_FUNDS_BEFORE_DEACTIVATE
            }

            contract to ContractState.INACTIVE
        } else {
            ArkPaymentContract(
                wallet.id,
                serverDescriptor,
                getNextSigningDescriptor(),
                unilateralExitDelay,
            ) to ContractState.AWAITING_FUNDS_BEFORE_DEACTIVATE
        }
    }

    /**
     * Attempts to find an eligible recyclable user descriptor among [inputContracts].
     *
     * Descriptor recycling checks descriptor ownership ([isOurDescriptor]) and scriptPubKey recyclability in storage ([isNotRecyclable]),
     * without checking for spendable funds.
     */
    private suspend fun tryGetRecyclableDescriptor(
        inputContracts: List<ArkContract>?,
        network: Network,
    ): String? {
        if (inputContracts.isNullOrEmpty()) return null

        val storedContracts = wallet.getContractEntities()

        inputContracts.filterIsInstance<ArkPaymentContract>().forEach { contract ->
            if (isNotRecyclable(contract.getScriptPubKey(network), storedContracts)) return@forEach
            if (isOurDescriptor(contract.userDescriptor)) {
                return contract.userDescriptor
            }
        }

        inputContracts.filterIsInstance<VHTLCContract>().forEach { contract ->
            if (isNotRecyclable(contract.getScriptPubKey(network), storedContracts)) return@forEach

            if (isOurDescriptor(contract.receiverDescriptor)) {
                return contract.receiverDescriptor
            }

            if (isOurDescriptor(contract.senderDescriptor)) {
                return contract.senderDescriptor
            }
        }
        return null
    }

    /**
     * Checks whether [script] belongs to any contract marked as non-recyclable in [storedContracts].
     */
    private fun isNotRecyclable(
        script: String,
        storedContracts: List<ContractEntity>,
    ): Boolean {
        val nonRecyclableContracts = storedContracts.filter { contract -> contract.isNotRecyclable() }

        val nonRecyclableScripts =
            nonRecyclableContracts
                .map { contract -> contract.scriptPubKey }
                .toHashSet()

        return nonRecyclableScripts.contains(script)
    }
}
