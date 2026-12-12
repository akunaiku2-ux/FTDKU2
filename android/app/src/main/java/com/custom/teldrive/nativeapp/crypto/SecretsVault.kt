package com.custom.teldrive.nativeapp.crypto

/**
 * Contract for secret material. Repositories depend on this interface so tests
 * (and any future non-Keystore backend) can substitute it.
 */
interface SecretBox {
    fun sealSecret(value: String): String
    fun openSecret(sealed: String): String
    fun sealUrl(value: String): String
    fun openUrl(sealed: String): String

    /** Best-effort unseal; returns empty string on tamper/corruption. */
    fun openSecretOrEmpty(sealed: String): String
}

/**
 * Single door for all secret material. Repositories must go through here —
 * direct [KeystoreManager] use outside this package is a review red flag.
 */
open class SecretsVault(private val keystore: KeystoreManager = KeystoreManager()) : SecretBox {

    override fun sealSecret(value: String): String = keystore.sealString(value)

    override fun openSecret(sealed: String): String = keystore.openString(sealed)

    override fun sealUrl(value: String): String = keystore.sealString(value)

    override fun openUrl(sealed: String): String = keystore.openString(sealed)

    override fun openSecretOrEmpty(sealed: String): String =
        if (sealed.isEmpty()) "" else runCatching { keystore.openString(sealed) }.getOrDefault("")
}
