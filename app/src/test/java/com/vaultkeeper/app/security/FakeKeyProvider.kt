package com.vaultkeeper.app.security

import java.security.InvalidAlgorithmParameterException
import java.security.PrivateKey
import java.security.PublicKey
import javax.crypto.spec.SecretKeySpec

/**
 * In-memory stand-in for the Android Keystore, shared by every JVM test that needs one.
 *
 * It was a private nested class in four separate test files until [KeyProvider] grew the auth-bound
 * key pair and all four broke at once. One copy means the next change to the interface is a single
 * edit rather than a scavenger hunt.
 *
 * The master key here is exportable, which is precisely what the real one is not -- that is the
 * point of the substitution. What stays real is everything built on top: the AES-GCM
 * transformation, the IV handling and the tag verification are the production code paths, because
 * SunJCE and AndroidKeyStore implement the same `AES/GCM/NoPadding` contract.
 *
 * The auth-bound half cannot be faked meaningfully on a JVM: its entire value is that the Keystore
 * enforces a fingerprint in the TEE, which has no software equivalent. So it reports itself absent,
 * which also exercises the path a device with no biometric hardware takes -- PIN only, no failure.
 */
internal class FakeKeyProvider : KeyProvider {

    private val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")

    override fun getOrCreateKey() = key

    override fun hasKey() = true

    override fun deleteKey() = Unit

    // What a real device with no enrolled biometric throws from key generation.
    override fun getOrCreateAuthBoundPublicKey(): PublicKey =
        throw InvalidAlgorithmParameterException("at least one biometric must be enrolled")

    override fun getAuthBoundPrivateKey(): PrivateKey? = null

    override fun hasAuthBoundKey() = false

    override fun deleteAuthBoundKey() = Unit
}
