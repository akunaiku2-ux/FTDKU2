// Package androidmode contains the Go engine patches that run only when
// TELDRIVE_ANDROID_MODE=1. Desktop/server behavior is untouched: every function
// here is opt-in and activated from cmd/teldrive after the config is loaded.
//
// The package is deliberately stdlib-only so its unit tests run without any
// network or database access.
package androidmode

import (
	"log/slog"
	"os"
	"strings"
)

// EnvAndroidMode is the switch the Android app sets when it exec()s
// libteldrive.so. Anything other than "1" keeps upstream behavior.
const EnvAndroidMode = "TELDRIVE_ANDROID_MODE"

// EnvDNSServers carries DNS server IPs discovered on-device by
// ConnectivityManager.getLinkProperties() (comma or space separated).
const EnvDNSServers = "TELDRIVE_DNS_SERVERS"

// EnvPIDFile is where the engine writes its PID so the Kotlin
// ProcessController can reap orphans on startup and after crashes.
const EnvPIDFile = "TELDRIVE_PID_FILE"

// Enabled reports whether Android mode is active.
func Enabled() bool {
	return strings.TrimSpace(os.Getenv(EnvAndroidMode)) == "1"
}

// Setup applies the Android-mode process-global fixes and returns a cleanup
// function. It is safe to call when Android mode is disabled (no-op cleanup).
//
// Fixes applied:
//  1. Pure-Go DNS resolver with TELDRIVE_DNS_SERVERS + public fallbacks
//     (Android has no /etc/resolv.conf).
//  2. Embedded root CA certificates for *.neon.tech and Telegram TLS.
//  3. PID file registration for orphan cleanup by the app process.
func Setup(logger *slog.Logger) (cleanup func(), err error) {
	if !Enabled() {
		return func() {}, nil
	}
	if logger == nil {
		logger = slog.Default()
	}
	servers := ParseDNSServers(os.Getenv(EnvDNSServers))
	SetDefaultResolver(servers, logger)
	roots := SetupCARoots(logger)
	logger.Info("androidmode.setup",
		"dnsServers", servers,
		"fallbacks", FallbackDNSServers,
		"extraCARoots", roots,
	)
	cleanupPid, err := WritePIDFile(os.Getenv(EnvPIDFile))
	if err != nil {
		return func() { RemovePIDFile(os.Getenv(EnvPIDFile)) }, err
	}
	return func() {
		cleanupPid()
	}, nil
}
