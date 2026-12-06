package com.arkade.core.wallet

import com.arkade.core.secureRandom
import com.arkade.core.wallet.addresses.SingleKeyAddressProvider
import com.arkade.core.wallet.signer.Signer
import fr.acinq.bitcoin.ByteVector32
import fr.acinq.bitcoin.Crypto
import fr.acinq.bitcoin.OutPoint
import fr.acinq.bitcoin.PrivateKey
import fr.acinq.bitcoin.Script
import fr.acinq.bitcoin.ScriptFlags
import fr.acinq.bitcoin.SigHash
import fr.acinq.bitcoin.Transaction
import fr.acinq.bitcoin.TxId
import fr.acinq.bitcoin.TxIn
import fr.acinq.bitcoin.TxOut
import fr.acinq.bitcoin.crypto.musig2.IndividualNonce
import fr.acinq.bitcoin.crypto.musig2.Musig2
import fr.acinq.bitcoin.crypto.musig2.SecretNonce
import fr.acinq.bitcoin.sat
import fr.acinq.bitcoin.utils.Either
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SingleKeySignerTest : SignerTest() {
    lateinit var signer: Signer
    lateinit var addressProvider: SingleKeyAddressProvider

    @Test
    override fun should_sign_transaction_successfully() {
        runTest {
            setup()
            val descriptor = addressProvider.getNextSigningDescriptor()
            testSigningTransaction(descriptor, signer)
        }
    }

    @Test
    override fun should_sign_message_using_schnorr_correctly() {
        runTest {
            setup()
            val descriptor = addressProvider.getNextSigningDescriptor()
            testSigningMessageUsingSchnorr(descriptor, signer)
        }
    }

    @Test
    override fun should_generate_different_nonces_for_the_same_descriptor_and_signing_session() {
        runTest {
            setup()
            var prevSecNonce: SecretNonce? = null
            var prevPubNonce: IndividualNonce? = null
            val cosigners =
                listOf(
                    PrivateKey.fromHex(secureRandom().toHexString()).publicKey(),
                    PrivateKey.fromHex(secureRandom().toHexString()).publicKey(),
                )
            val descriptor = addressProvider.getNextSigningDescriptor()
            val sessionId = ByteVector32.One

            for (i in 0..21) {
                val secPubNonces =
                    signer.generateNonce(
                        sessionId,
                        descriptor,
                        cosigners,
                        null,
                    )
                assertNotEquals(secPubNonces.first, prevSecNonce)
                assertNotEquals(secPubNonces.second, prevPubNonce)
                prevSecNonce = secPubNonces.first
                prevPubNonce = secPubNonces.second
            }
        }
    }

    @Test
    override fun should_create_partial_musig2_signature_successfully() {
        runTest {
            setup()
            val descriptor = addressProvider.getNextSigningDescriptor()
            val alicePubKey = signer.publicKey(descriptor)

            val bobPriv = PrivateKey(secureRandom())
            val bobPubKey = bobPriv.publicKey()

            val pubKeys =
                listOf(
                    alicePubKey,
                    bobPriv.publicKey(),
                )

            val aggregatedPubKey = Musig2.aggregateKeys(pubKeys)
            val lockScript = Script.pay2tr(aggregatedPubKey, Crypto.TaprootTweak.KeyPathTweak)

            val prevTxOut = TxOut(700_000.sat(), lockScript)
            val outpoint = OutPoint(TxId(ByteVector32.One), 0)

            val inputs = listOf(TxIn(outpoint, TxIn.SEQUENCE_FINAL))
            val outputs = listOf(TxOut(500_000.sat(), Script.pay2wpkh(bobPriv.publicKey())))
            val tx =
                Transaction(
                    2,
                    inputs,
                    outputs,
                    0,
                )

            val prevTxOuts = listOf(prevTxOut)
            val sigHash = tx.hashForSigningTaprootKeyPath(0, prevTxOuts, SigHash.SIGHASH_DEFAULT)

            val (aliceSecNonce, alicePubNonce) =
                signer.generateNonce(
                    ByteVector32(secureRandom()),
                    descriptor,
                    pubKeys,
                    sigHash,
                )

            val (bobSecNonce, bobPubNonce) =
                Musig2.generateNonce(
                    ByteVector32(secureRandom()),
                    Either.Left(bobPriv),
                    pubKeys,
                    sigHash,
                    null,
                )

            val pubNonces = listOf(alicePubNonce, bobPubNonce)

            val alicePartialSig =
                signer.signMusig(
                    descriptor,
                    tx,
                    prevTxOuts,
                    0,
                    aliceSecNonce,
                    pubKeys,
                    pubNonces,
                    null,
                )

            val session = Musig2.taprootSession(tx, 0, prevTxOuts, pubKeys, pubNonces, null).right!!

            val isAliceSigCorrect = session.verify(alicePartialSig, alicePubNonce, alicePubKey)
            assertTrue(isAliceSigCorrect)

            val bobPartialSig = session.sign(bobSecNonce, bobPriv).right!!

            val isBobSigCorrect = session.verify(bobPartialSig, bobPubNonce, bobPubKey)
            assertTrue(isBobSigCorrect)

            val completeSig = session.aggregateSigs(listOf(alicePartialSig, bobPartialSig)).right!!

            val signedTx = tx.updateWitness(0, Script.witnessKeyPathPay2tr(completeSig))
            signedTx.correctlySpends(mapOf(outpoint to prevTxOut), ScriptFlags.MANDATORY_SCRIPT_VERIFY_FLAGS)
        }
    }

    private suspend fun setup() {
        val serverInfo = getArkServerInfo()
        val wallet =
            Wallet.create(
                "nsec1wr49duqpjavggh78ewu9zlcuvw5huh6x5kqweqwnmjgw78kqqt6qsk0w9k",
                serverInfo = serverInfo,
                dbBuilder = dbBuilder,
            )
        signer = wallet.signer
        addressProvider = SingleKeyAddressProvider(serverInfo, wallet, signer.accountDescriptor())
    }
}
