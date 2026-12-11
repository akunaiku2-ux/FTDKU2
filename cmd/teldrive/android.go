package main

import (
	"log/slog"

	"github.com/tgdrive/teldrive/v2/internal/androidmode"
)

// maybeAndroidSetup applies the TELDRIVE_ANDROID_MODE=1 fixes (pure-Go DNS,
// embedded CA roots, PID file for orphan reaping) and returns the cleanup
// that removes the PID file on exit. Desktop/server runs are untouched.
//
// Call it after the config-backed logger exists and before app.New so the very
// first Neon TLS dial already trusts the embedded roots.
func maybeAndroidSetup(logger *slog.Logger) (cleanup func()) {
	if !androidmode.Enabled() {
		return func() {}
	}
	if logger == nil {
		logger = slog.Default()
	}
	cleanup, err := androidmode.Setup(logger)
	if err != nil {
		logger.Error("androidmode.setup_failed", "error", err)
		return func() {}
	}
	return cleanup
}
