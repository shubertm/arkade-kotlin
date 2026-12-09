package com.arkade.core.taproot

import com.arkade.core.isHex
import com.arkade.core.toXOnlyPubKey
import fr.acinq.bitcoin.DeterministicWallet
import fr.acinq.bitcoin.KeyPath
import fr.acinq.bitcoin.OP_1
import fr.acinq.bitcoin.OP_PUSHDATA
import fr.acinq.bitcoin.Script
import fr.acinq.bitcoin.XonlyPublicKey

/**
 * Constructs a P2TR (Pay-to-Taproot) `scriptPubKey` from a Taproot output key.
 *
 * The resulting script is `OP_1 <outputKey>`, which is the standard witness version 1
 * script used for Taproot outputs (BIP-341).
 *
 * @param outputKey the 32-byte x-only Taproot output public key.
 * @return the serialized P2TR scriptPubKey as a byte array.
 */
fun getTaprootScriptPubKey(outputKey: ByteArray): ByteArray {
    val asm = listOf(OP_1, OP_PUSHDATA(outputKey))
    val scriptPubKey = Script.write(asm)
    return scriptPubKey
}

/**
 * Parses or normalizes a Taproot descriptor string.
 *
 * Accepts either a raw hex-encoded compressed (33-byte) or x-only (32-byte) public key, or an
 * existing `tr(<pubKeyHex>)` descriptor. In both cases the inner key is converted to its x-only
 * representation and the result is returned as a canonical `tr(<xOnlyPubKeyHex>)` descriptor,
 * e.g. `tr(a19310a999207dbd9a03d20f649e37c7a578a07d75e6fa19aa3f33fc6b15622c)`.
 *
 * @param string a hex-encoded compressed (33-byte) or x-only (32-byte) public key, or an
 * existing Taproot descriptor in the form `tr(<pubKeyHex>)`.
 * @return a normalized Taproot descriptor string `tr(<xOnlyPubKeyHex>)`.
 */
fun parseTaprootDescriptor(string: String): String {
    if (string.startsWith("tr(") && string.endsWith(")")) {
        return "tr(${string.removeSurrounding("tr(", ")").toXOnlyPubKey().value.toHex()})"
    }
    val xOnlyPubKey = string.toXOnlyPubKey()
    return "tr(${xOnlyPubKey.value.toHex()})"
}

/**
 * Extracts the x-only public key hex string from a Taproot descriptor.
 *
 * Parses the inner value from a descriptor of the form `tr(<pubKeyHex>)` by extracting
 * the substring between the first `(` and the last `)`.
 *
 * @param descriptor a Taproot descriptor string (e.g. `tr(<xOnlyPubKeyHex>)`).
 * @return the hex-encoded x-only public key contained in the descriptor.
 */
fun pubKeyFromTaprootDescriptor(descriptor: String): String {
    val descriptorInput = descriptor.removeSurrounding("tr(", ")")
    if (descriptorInput.isHex()) {
        return descriptorInput.toXOnlyPubKey().value.toHex()
    }
    return pubKeyFromHDTaprootDescriptor(descriptor)
}

/**
 * Wraps this [XonlyPublicKey] in a canonical `tr(<xOnlyPubKeyHex>)` Taproot descriptor string.
 *
 * @return The Taproot descriptor string.
 */
fun XonlyPublicKey.taprootDescriptor(): String = "tr(${this.value.toHex()})"

/**
 * Extracts and derives the x-only public key from an HD account Taproot descriptor.
 *
 * Accepts only HD descriptors of the form `tr([<fingerprint>/...]<extendedPubKey>/<path>)`. It decodes
 * the extended public key, derives the child public key along `<path>`, and returns its x-only public key
 * as a hex string.
 *
 * Single-key descriptors (such as `tr(<xOnlyPubKeyHex>)`) are not supported directly by this function;
 * callers handling arbitrary or single-key descriptors should use [pubKeyFromTaprootDescriptor] instead.
 *
 * @param descriptor An HD Taproot descriptor string (e.g. `tr([<fingerprint>/86'/0'/0']<extendedPubKey>/0/0)`).
 * @return The hex-encoded x-only public key derived from the HD descriptor.
 */
fun pubKeyFromHDTaprootDescriptor(descriptor: String): String {
    val accountPubKeyStr = descriptor.substringAfter("]").substringBefore("/")
    val (_, accountPubKey) = DeterministicWallet.ExtendedPublicKey.decode(accountPubKeyStr)
    val keyPath = descriptor.substringAfter("]").substringAfter("/").substringBefore(")")
    val receiveKeyPath = KeyPath.fromPath(keyPath)
    val receivePubKey = accountPubKey.derivePublicKey(receiveKeyPath)
    return receivePubKey.publicKey
        .xOnly()
        .value
        .toHex()
}
