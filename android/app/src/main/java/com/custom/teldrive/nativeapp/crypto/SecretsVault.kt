package com.custom.teldrive.nativeapp.crypto

/**
 * Single door for all secret material. Repositories must go through here —
 * direct [KeystoreManager] use outside this package is a review red flag.
 */
class SecretsVault(private val keystore: KeystoreManager = KeystoreManager()) {

    fun sealSecret(value: String): String = keystore.sealString(value)

    fun openSecret(sealed: String): String = keystore.openString(sealed)

    fun sealUrl(value: String): String = keystore.sealString(value)

    fun openUrl(sealed: String): String = keystore.openString(sealed)

    /** Best-effort unseal; returns empty string on tamper/corruption. */
    fun openSecretOrEmpty(sealed: String): String =
        if (sealed.isEmpty()) "" else runCatching { keystore.openString(sealed) }.getOrDefault("")
}
