package com.arkade.core.wallet.addresses

import com.arkade.core.ArkServerInfo
import com.arkade.core.contracts.ArkBoardingContract
import com.arkade.core.contracts.ArkContract
import com.arkade.core.contracts.ArkPaymentContract
import com.arkade.core.contracts.ContractState
import com.arkade.core.contracts.HashLockedArkPaymentContract
import com.arkade.core.contracts.UnknownArkContract
import com.arkade.core.script.HashLockTapScript
import com.arkade.core.secureRandom
import com.arkade.core.taproot.taprootDescriptor
import com.arkade.core.toBlockHeight
import com.arkade.core.wallet.Wallet

/**
 * [AddressProvider] for single-key wallets.
 *
 * Since a single-key wallet always signs with the same key, this implementation always
 * returns the same [accountDescriptor] and compares descriptors by the embedded public key
 * rather than by a derived index.
 *
 * @param accountDescriptor The wallet's fixed output descriptor.
 */
class SingleKeyAddressProvider(
    private val serverInfo: ArkServerInfo,
    private val wallet: Wallet,
    private val accountDescriptor: String,
) : AddressProvider {
    /**
     * Checks whether [descriptor] carries the same public key as [accountDescriptor].
     *
     * The public key is extracted as the substring between `]` and `/` in each descriptor.
     *
     * @param descriptor The descriptor to check.
     * @return `true` if the public keys match, `false` otherwise.
     */
    override suspend fun isOurDescriptor(descriptor: String): Boolean {
        val expectedPublicKey =
            accountDescriptor
                .substringAfter("]")
                .substringBefore("/")
        val actualPublicKey =
            descriptor
                .substringAfter("]")
                .substringBefore("/")
        return expectedPublicKey == actualPublicKey
    }

    /**
     * Returns the wallet's fixed [accountDescriptor], since single-key wallets have no
     * per-index derivation.
     *
     * @return The wallet's [accountDescriptor].
     */
    override suspend fun getNextSigningDescriptor(): String = accountDescriptor

    /**
     * Derives the next [ArkContract] for single-key wallets based on [purpose].
     *
     * Single-key wallets always use the fixed account descriptor (`accountDescriptor`) without descriptor index advancement.
     * Derivation without [inputContracts] returns a contract with the same fixed account descriptor to be saved via the
     * ordinary replacement path.
     *
     * @param purpose The contract purpose.
     * @param state The target contract state (ignored for [ArkContract.Purpose.SEND_TO_SELF], which always returns [ContractState.ACTIVE]).
     * @param inputContracts Candidate input contracts (ignored for single-key descriptor recycling).
     * @return A [Triple] containing the derived contract, the provider-selected [ContractState], and optional metadata.
     */
    override suspend fun getNextContract(
        purpose: ArkContract.Purpose,
        state: ContractState,
        inputContracts: List<ArkContract>?,
    ): Triple<ArkContract, ContractState, Map<String, String>?> {
        val signingDescriptor = getNextSigningDescriptor()
        val serverDescriptor = serverInfo.signerPubKey.taprootDescriptor()
        val unilateralExitDelay = serverInfo.unilateralExitDelay.inWholeSeconds.toBlockHeight()

        val (contract: ArkContract, state: ContractState) =
            when (purpose) {
                ArkContract.Purpose.BOARDING ->
                    ArkBoardingContract(
                        wallet.id,
                        serverDescriptor,
                        signingDescriptor,
                        serverInfo.boardingExitDelay.inWholeSeconds.toBlockHeight(),
                    ) to state
                ArkContract.Purpose.SEND_TO_SELF ->
                    ArkPaymentContract(
                        wallet.id,
                        serverDescriptor,
                        signingDescriptor,
                        unilateralExitDelay,
                    ) to ContractState.ACTIVE
                else ->
                    HashLockedArkPaymentContract(
                        wallet.id,
                        serverDescriptor,
                        signingDescriptor,
                        unilateralExitDelay,
                        secureRandom(),
                        HashLockTapScript.HashLockType.HASH160,
                    ) to state
            }

        var metadata: Map<String, String>? = null
        if (contract is UnknownArkContract) {
            metadata = mapOf("Source" to "sweep-destination")
        }
        return Triple(contract, state, metadata)
    }
}
