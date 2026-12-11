package androidmode

import (
	"crypto/x509"
	"encoding/pem"
	"log/slog"
	"os"
	"path/filepath"
)

// systemCADir is the Android system trust store. It is readable on real
// devices; on desktop it simply does not exist and is skipped.
const systemCADir = "/system/etc/security/cacerts"

// The curated fallback roots (golang.org/x/crypto/x509roots/fallback) are
// blank-imported in caroots_fallback.go; they register into the crypto/x509
// system pool at init, keeping TLS verification working for *.neon.tech (Neon
// PostgreSQL) and Telegram endpoints even on Android images with an empty or
// missing system store.

// SetupCARoots appends any readable system CAs to the process certificate pool
// and returns how many extra certificates were loaded. The embedded fallback
// roots are active as soon as this package is linked.
func SetupCARoots(logger *slog.Logger) int {
	if logger == nil {
		logger = slog.Default()
	}
	return loadCADir(systemCADir, logger)
}

// loadCADir parses every PEM certificate in dir into the system pool. Files
// with no PEM blocks (Android hash-format DER files named *.0) are handled by
// parseCertFile. Returns the number of certificates added.
func loadCADir(dir string, logger *slog.Logger) int {
	pool, err := x509.SystemCertPool()
	if err != nil || pool == nil {
		logger.Debug("androidmode.caroots.no_system_pool", "error", err)
		return 0
	}
	entries, err := os.ReadDir(dir)
	if err != nil {
		logger.Debug("androidmode.caroots.dir_unreadable", "dir", dir, "error", err)
		return 0
	}
	added := 0
	for _, entry := range entries {
		if entry.IsDir() {
			continue
		}
		path := filepath.Join(dir, entry.Name())
		for _, cert := range parseCertFile(path) {
			pool.AddCert(cert)
			added++
		}
	}
	logger.Debug("androidmode.caroots.loaded", "dir", dir, "count", added)
	return added
}

// parseCertFile extracts certificates from a file containing either PEM blocks
// or a single DER certificate (Android's "<hash>.0" format).
func parseCertFile(path string) []*x509.Certificate {
	data, err := os.ReadFile(path)
	if err != nil || len(data) == 0 {
		return nil
	}
	var certs []*x509.Certificate
	rest := data
	for {
		var block *pem.Block
		block, rest = pem.Decode(rest)
		if block == nil {
			break
		}
		if block.Type != "CERTIFICATE" {
			continue
		}
		cert, err := x509.ParseCertificate(block.Bytes)
		if err == nil {
			certs = append(certs, cert)
		}
	}
	if len(certs) == 0 {
		if cert, err := x509.ParseCertificate(data); err == nil {
			certs = append(certs, cert)
		}
	}
	return certs
}
