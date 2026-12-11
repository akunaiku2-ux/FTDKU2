package androidmode

// The curated Mozilla root set from golang.org/x/crypto/x509roots/fallback is
// registered into the crypto/x509 system pool on first use. This fixes TLS
// verification on Android images with missing/empty system trust stores for
// *.neon.tech (Neon PostgreSQL) and Telegram endpoints. Loading
// /system/etc/security/cacerts on top happens in SetupCARoots (caroots.go).
import _ "golang.org/x/crypto/x509roots/fallback"
