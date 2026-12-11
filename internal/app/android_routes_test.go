package app

import (
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"github.com/go-chi/chi/v5"

	"github.com/tgdrive/teldrive/v2/internal/androidmode"
	"github.com/tgdrive/teldrive/v2/internal/api"
)

type fakeAuthenticator struct {
	bearer map[string]api.Identity
	apiKey map[string]api.Identity
}

func (f *fakeAuthenticator) AuthenticateBearer(_ context.Context, token string) (api.Identity, error) {
	if identity, ok := f.bearer[token]; ok {
		return identity, nil
	}
	return api.Identity{}, api.ErrUnauthenticated
}

func (f *fakeAuthenticator) AuthenticateAPIKey(_ context.Context, key string) (api.Identity, error) {
	if identity, ok := f.apiKey[key]; ok {
		return identity, nil
	}
	return api.Identity{}, api.ErrUnauthenticated
}

type fakeVerifier struct {
	gotUserID   int64
	gotToken    string
	gotChannels []int64
	calls       int
	result      androidmode.BotVerifyResult
	err         error
}

func (f *fakeVerifier) VerifyBot(_ context.Context, userID int64, token string, channelIDs []int64) (androidmode.BotVerifyResult, error) {
	f.calls++
	f.gotUserID = userID
	f.gotToken = token
	f.gotChannels = append([]int64{}, channelIDs...)
	return f.result, f.err
}

func newAndroidTestRouter(t *testing.T, verifier botAdminVerifier) *chi.Mux {
	t.Helper()
	authenticator := &fakeAuthenticator{
		bearer: map[string]api.Identity{"jwt-good": {UserID: 7, Roles: []string{"user"}}},
		apiKey: map[string]api.Identity{"key-good": {UserID: 8, Roles: []string{"user"}}},
	}
	router := chi.NewRouter()
	registerAndroidRoutes(router, authenticator, verifier, nil)
	return router
}

func TestPingEndpoint(t *testing.T) {
	t.Parallel()
	router := newAndroidTestRouter(t, nil)
	response := httptest.NewRecorder()
	router.ServeHTTP(response, httptest.NewRequest(http.MethodGet, "/api/ping", nil))
	if response.Code != http.StatusOK || !strings.Contains(response.Body.String(), `"status":"ok"`) {
		t.Fatalf("GET /api/ping = %d %q", response.Code, response.Body.String())
	}
}

func TestBotVerifyRequiresAuth(t *testing.T) {
	t.Parallel()
	verifier := &fakeVerifier{result: androidmode.BotVerifyResult{Status: androidmode.BotAdminReady}}
	router := newAndroidTestRouter(t, verifier)
	for _, header := range []map[string]string{
		{},
		{"Authorization": "Bearer jwt-bad"},
		{"X-API-Key": "key-bad"},
	} {
		request := httptest.NewRequest(http.MethodPost, "/api/users/bots/verify", strings.NewReader(`{"token":"1:abc"}`))
		for name, value := range header {
			request.Header.Set(name, value)
		}
		response := httptest.NewRecorder()
		router.ServeHTTP(response, request)
		if response.Code != http.StatusUnauthorized {
			t.Fatalf("unauthorized request = %d %q", response.Code, response.Body.String())
		}
	}
	if verifier.calls != 0 {
		t.Fatalf("verifier called %d times without auth", verifier.calls)
	}
}

func TestBotVerifyWithBearerToken(t *testing.T) {
	t.Parallel()
	verifier := &fakeVerifier{result: androidmode.BotVerifyResult{
		Token:  "42:***",
		Status: androidmode.BotAdminReady,
		Bot:    &androidmode.BotIdentity{ID: 42, Username: "upload_bot"},
	}}
	router := newAndroidTestRouter(t, verifier)
	body := `{"token":"42:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA","channels":[100,200]}`
	request := httptest.NewRequest(http.MethodPost, "/api/users/bots/verify", strings.NewReader(body))
	request.Header.Set("Authorization", "Bearer jwt-good")
	response := httptest.NewRecorder()
	router.ServeHTTP(response, request)

	if response.Code != http.StatusOK {
		t.Fatalf("status = %d %q", response.Code, response.Body.String())
	}
	var result androidmode.BotVerifyResult
	if err := json.Unmarshal(response.Body.Bytes(), &result); err != nil {
		t.Fatalf("decode response: %v (%q)", err, response.Body.String())
	}
	if result.Status != androidmode.BotAdminReady || result.Bot == nil || result.Bot.ID != 42 {
		t.Fatalf("result = %#v", result)
	}
	if verifier.gotUserID != 7 || verifier.gotToken != "42:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA" {
		t.Fatalf("verifier args = user %d token %q", verifier.gotUserID, verifier.gotToken)
	}
	if len(verifier.gotChannels) != 2 || verifier.gotChannels[0] != 100 || verifier.gotChannels[1] != 200 {
		t.Fatalf("channels = %v", verifier.gotChannels)
	}
}

func TestBotVerifyWithAPIKey(t *testing.T) {
	t.Parallel()
	verifier := &fakeVerifier{result: androidmode.BotVerifyResult{Status: androidmode.BotInvalidToken}}
	router := newAndroidTestRouter(t, verifier)
	request := httptest.NewRequest(http.MethodPost, "/api/users/bots/verify", strings.NewReader(`{"token":"bad"}`))
	request.Header.Set("X-API-Key", "key-good")
	response := httptest.NewRecorder()
	router.ServeHTTP(response, request)
	if response.Code != http.StatusOK {
		t.Fatalf("status = %d %q", response.Code, response.Body.String())
	}
	if verifier.gotUserID != 8 {
		t.Fatalf("user = %d, want 8", verifier.gotUserID)
	}
}

func TestBotVerifyBadBodies(t *testing.T) {
	t.Parallel()
	verifier := &fakeVerifier{result: androidmode.BotVerifyResult{Status: androidmode.BotAdminReady}}
	router := newAndroidTestRouter(t, verifier)
	cases := []struct {
		name string
		body string
	}{
		{"not json", "{{{"},
		{"missing token", `{"channels":[]}`},
		{"too many channels", `{"token":"1:x","channels":[1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16,17,18,19,20,21,22,23,24,25,26,27,28,29,30,31,32,33,34,35,36,37,38,39,40,41,42,43,44,45,46,47,48,49,50,51,52,53,54,55,56,57,58,59,60,61,62,63,64,65]}`},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			t.Parallel()
			request := httptest.NewRequest(http.MethodPost, "/api/users/bots/verify", strings.NewReader(tc.body))
			request.Header.Set("Authorization", "Bearer jwt-good")
			response := httptest.NewRecorder()
			router.ServeHTTP(response, request)
			if response.Code != http.StatusBadRequest {
				t.Fatalf("status = %d %q", response.Code, response.Body.String())
			}
		})
	}
}

func TestBotVerifyUnavailableBackend(t *testing.T) {
	t.Parallel()
	router := newAndroidTestRouter(t, nil)
	request := httptest.NewRequest(http.MethodPost, "/api/users/bots/verify", strings.NewReader(`{"token":"1:x"}`))
	request.Header.Set("Authorization", "Bearer jwt-good")
	response := httptest.NewRecorder()
	router.ServeHTTP(response, request)
	if response.Code != http.StatusServiceUnavailable {
		t.Fatalf("status = %d, want 503 when no verifier is wired", response.Code)
	}
}

func TestBotVerifyTransportFailure(t *testing.T) {
	t.Parallel()
	verifier := &fakeVerifier{err: errBotVerificationUnavailable}
	router := newAndroidTestRouter(t, verifier)
	request := httptest.NewRequest(http.MethodPost, "/api/users/bots/verify", strings.NewReader(`{"token":"1:x"}`))
	request.Header.Set("Authorization", "Bearer jwt-good")
	response := httptest.NewRecorder()
	router.ServeHTTP(response, request)
	if response.Code != http.StatusBadGateway {
		t.Fatalf("status = %d, want 502", response.Code)
	}
}
