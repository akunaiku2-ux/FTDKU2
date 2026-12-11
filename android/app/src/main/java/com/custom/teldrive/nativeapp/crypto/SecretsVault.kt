package com.custom.teldrive.nativeapp.crypto

/**
 * Single door for all secret material. Repositories must go through here —
 * direct [KeystoreManager] use outside this package is a review red flag.
 */
open class SecretsVault(private val keystore: KeystoreManager = KeystoreManager()) {

    open fun sealSecret(value: String): String = keystore.sealString(value)

    open fun openSecret(sealed: String): String = keystore.openString(sealed)

    open fun sealUrl(value: String): String = keystore.sealString(value)

    open fun openUrl(sealed: String): String = keystore.openString(sealed)

    /** Best-effort unseal; returns empty string on tamper/corruption. */
    open fun openSecretOrEmpty(sealed: String): String =
        if (sealed.isEmpty()) "" else runCatching { keystore.openString(sealed) }.getOrDefault("")
}
