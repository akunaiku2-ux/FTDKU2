package app

import (
	"context"
	"encoding/json"
	"errors"
	"log/slog"
	"net/http"
	"strings"

	"github.com/go-chi/chi/v5"

	"github.com/tgdrive/teldrive/v2/internal/androidmode"
	"github.com/tgdrive/teldrive/v2/internal/api"
)

// botAdminVerifier validates bot tokens and channel-admin rights for the
// Android Bot Pool Manager. The production implementation lives in
// android_botcheck.go (gotd-backed); tests substitute fakes.
type botAdminVerifier interface {
	VerifyBot(ctx context.Context, userID int64, token string, channelIDs []int64) (androidmode.BotVerifyResult, error)
}

// botVerifyRequest is the JSON body of POST /api/users/bots/verify.
type botVerifyRequest struct {
	Token    string  `json:"token"`
	Channels []int64 `json:"channels"`
}

// registerAndroidRoutes mounts the extra endpoints the native Android client
// needs on the same chi router as the ogen API. chi's routing tree prefers the
// static paths over the "/api/*" strip-prefix handler registered in
// routeApplication, so these win for their exact URLs.
func registerAndroidRoutes(router chi.Router, authenticator api.Authenticator, verifier botAdminVerifier, logger *slog.Logger) {
	if logger == nil {
		logger = slog.Default()
	}
	router.Get("/api/ping", func(w http.ResponseWriter, _ *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		_, _ = w.Write([]byte(`{"status":"ok","service":"teldrive"}`))
	})
	router.Post("/api/users/bots/verify", func(w http.ResponseWriter, r *http.Request) {
		identity, err := authenticateAndroidRequest(r, authenticator)
		if err != nil {
			writeAndroidError(w, http.StatusUnauthorized, "authentication required")
			return
		}
		var request botVerifyRequest
		decoder := json.NewDecoder(http.MaxBytesReader(w, r.Body, 1<<20))
		if err := decoder.Decode(&request); err != nil {
			writeAndroidError(w, http.StatusBadRequest, "invalid JSON body")
			return
		}
		if strings.TrimSpace(request.Token) == "" {
			writeAndroidError(w, http.StatusBadRequest, "token is required")
			return
		}
		if len(request.Channels) > 64 {
			writeAndroidError(w, http.StatusBadRequest, "too many channels requested")
			return
		}
		if verifier == nil {
			writeAndroidError(w, http.StatusServiceUnavailable, "bot verification unavailable")
			return
		}
		result, err := verifier.VerifyBot(r.Context(), identity.UserID, request.Token, request.Channels)
		if err != nil {
			logger.Warn("android.bots.verify_failed", "user", identity.UserID, "error", err)
			writeAndroidError(w, http.StatusBadGateway, "verification failed")
			return
		}
		w.Header().Set("Content-Type", "application/json")
		if err := json.NewEncoder(w).Encode(result); err != nil {
			logger.Debug("android.bots.encode_failed", "error", err)
		}
	})
}

// authenticateAndroidRequest accepts the same credentials as the ogen API:
// an Authorization: Bearer <JWT> header or an X-API-Key header.
func authenticateAndroidRequest(r *http.Request, authenticator api.Authenticator) (api.Identity, error) {
	if authenticator == nil {
		return api.Identity{}, api.ErrUnauthenticated
	}
	if token := strings.TrimSpace(strings.TrimPrefix(r.Header.Get("Authorization"), "Bearer ")); token != "" && strings.HasPrefix(r.Header.Get("Authorization"), "Bearer ") {
		identity, err := authenticator.AuthenticateBearer(r.Context(), token)
		if err != nil || identity.UserID <= 0 {
			return api.Identity{}, api.ErrUnauthenticated
		}
		return identity, nil
	}
	if key := strings.TrimSpace(r.Header.Get("X-API-Key")); key != "" {
		identity, err := authenticator.AuthenticateAPIKey(r.Context(), key)
		if err != nil || identity.UserID <= 0 {
			return api.Identity{}, api.ErrUnauthenticated
		}
		return identity, nil
	}
	return api.Identity{}, api.ErrUnauthenticated
}

func writeAndroidError(w http.ResponseWriter, status int, message string) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(map[string]string{"error": message})
}

var errBotVerificationUnavailable = errors.New("bot verification unavailable")
