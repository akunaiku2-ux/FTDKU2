package androidmode

import (
	"context"
	"errors"
	"testing"
	"time"
)

type fakeTransport struct {
	identities map[string]BotIdentity
	resolveErr map[string]error
	channels   map[int64]map[int64]ChannelCheck
}

func (f *fakeTransport) ResolveBot(_ context.Context, token string) (BotIdentity, error) {
	if err := f.resolveErr[token]; err != nil {
		return BotIdentity{}, err
	}
	if identity, ok := f.identities[token]; ok {
		return identity, nil
	}
	return BotIdentity{}, ErrInvalidToken
}

func (f *fakeTransport) CheckChannel(_ context.Context, _ string, botID, channelID int64) (ChannelCheck, error) {
	if byChannel, ok := f.channels[botID]; ok {
		if check, ok := byChannel[channelID]; ok {
			return check, nil
		}
	}
	return ChannelCheck{ChannelID: channelID}, errors.New("unknown channel")
}

const testToken = "123456789:AAEAAEAAEAAEAAEAAEAAEAAEAAEAAEAAEAA"

func TestValidBotToken(t *testing.T) {
	t.Parallel()
	if !ValidBotToken(testToken) {
		t.Fatalf("ValidBotToken(%q) = false", testToken)
	}
	for _, bad := range []string{"", "abc", "123:short", "nocolon", "12 34:AAAAAA"} {
		if ValidBotToken(bad) {
			t.Fatalf("ValidBotToken(%q) = true", bad)
		}
	}
}

func TestBotIDFromToken(t *testing.T) {
	t.Parallel()
	id, err := BotIDFromToken(testToken)
	if err != nil || id != 123456789 {
		t.Fatalf("BotIDFromToken() = %d, %v", id, err)
	}
	if _, err := BotIDFromToken("garbage"); !errors.Is(err, ErrInvalidToken) {
		t.Fatalf("BotIDFromToken(garbage) error = %v, want ErrInvalidToken", err)
	}
}

func TestVerifyMalformedToken(t *testing.T) {
	t.Parallel()
	verifier := NewBotVerifier(&fakeTransport{}, nil)
	result := verifier.Verify(context.Background(), "not-a-token", nil)
	if result.Status != BotInvalidToken {
		t.Fatalf("status = %q, want %q", result.Status, BotInvalidToken)
	}
}

func TestVerifyResolvesIdentity(t *testing.T) {
	t.Parallel()
	transport := &fakeTransport{
		identities: map[string]BotIdentity{testToken: {ID: 42, Username: "up_bot"}},
	}
	verifier := NewBotVerifier(transport, nil)
	result := verifier.Verify(context.Background(), testToken, nil)
	if result.Status != BotAdminReady || result.Bot == nil || result.Bot.ID != 42 {
		t.Fatalf("result = %#v", result)
	}
	if result.Token != "123456789:***" {
		t.Fatalf("token not masked: %q", result.Token)
	}
}

func TestVerifyRejectedToken(t *testing.T) {
	t.Parallel()
	transport := &fakeTransport{
		resolveErr: map[string]error{testToken: errors.New("AUTH_KEY_UNREGISTERED for token " + testToken)},
	}
	verifier := NewBotVerifier(transport, nil)
	result := verifier.Verify(context.Background(), testToken, nil)
	if result.Status != BotInvalidToken {
		t.Fatalf("status = %q, want %q", result.Status, BotInvalidToken)
	}
	if result.Detail == "" || containsToken(result.Detail) {
		t.Fatalf("detail must be sanitized: %q", result.Detail)
	}
}

func containsToken(s string) bool {
	return len(s) > 0 && (tokenLike.MatchString(s))
}

func TestVerifyChannelStates(t *testing.T) {
	t.Parallel()
	transport := &fakeTransport{
		identities: map[string]BotIdentity{testToken: {ID: 42, Username: "up_bot"}},
		channels: map[int64]map[int64]ChannelCheck{
			42: {
				100: {ChannelID: 100, Member: true, Admin: true, CanUpload: true},
				200: {ChannelID: 200, Member: true, Admin: true, CanUpload: true},
				300: {ChannelID: 300, Member: true, Admin: true, CanUpload: false},
				400: {ChannelID: 400, Member: false},
			},
		},
	}
	verifier := NewBotVerifier(transport, nil)
	ctx := context.Background()

	if got := verifier.Verify(ctx, testToken, []int64{100, 200}); got.Status != BotAdminReady {
		t.Fatalf("ready channels status = %q", got.Status)
	}
	if got := verifier.Verify(ctx, testToken, []int64{400}); got.Status != BotNotInChannel {
		t.Fatalf("missing member status = %q", got.Status)
	}
	if got := verifier.Verify(ctx, testToken, []int64{100, 400}); got.Status != BotNotInChannel {
		t.Fatalf("mixed member status = %q", got.Status)
	}
	if got := verifier.Verify(ctx, testToken, []int64{300}); got.Status != BotMissingAdminRights {
		t.Fatalf("no-upload status = %q", got.Status)
	}
	// Per-channel detail is preserved for the UI.
	got := verifier.Verify(ctx, testToken, []int64{100, 300})
	if len(got.Channels) != 2 {
		t.Fatalf("channels = %#v", got.Channels)
	}
}

func TestVerifyCooldown(t *testing.T) {
	t.Parallel()
	now := time.Unix(1_000_000, 0)
	transport := &fakeTransport{identities: map[string]BotIdentity{testToken: {ID: 42}}}
	verifier := NewBotVerifier(transport, func() time.Time { return now })
	verifier.RecordFloodWait(42, now.Add(90*time.Second))

	result := verifier.Verify(context.Background(), testToken, []int64{100})
	if result.Status != BotCooldown {
		t.Fatalf("status = %q, want %q", result.Status, BotCooldown)
	}
	if result.RetryAfter < 89 || result.RetryAfter > 91 {
		t.Fatalf("retryAfter = %d, want ~90", result.RetryAfter)
	}
	// After the cooldown expires the transport is consulted again.
	now = now.Add(2 * time.Minute)
	if got := verifier.Verify(context.Background(), testToken, nil); got.Status != BotAdminReady {
		t.Fatalf("post-cooldown status = %q", got.Status)
	}
}

func TestUploadRotationSkipsCooldownsAndFallsBack(t *testing.T) {
	t.Parallel()
	now := time.Unix(2_000_000, 0)
	state := NewUploadRotationState([]int64{1, 2, 3}, func() time.Time { return now })
	if id, ok := state.Next(); !ok || id != 1 {
		t.Fatalf("first Next() = %d, %v", id, ok)
	}
	state.MarkFloodWait(2, now.Add(time.Minute))
	if id, ok := state.Next(); !ok || id != 3 {
		t.Fatalf("skip cooling Next() = %d, %v", id, ok)
	}
	if id, ok := state.Next(); !ok || id != 1 {
		t.Fatalf("wrap Next() = %d, %v", id, ok)
	}
	// Everything cooling ⇒ fall back to the user session.
	state.MarkFloodWait(1, now.Add(time.Minute))
	state.MarkFloodWait(3, now.Add(time.Minute))
	if id, ok := state.Next(); ok || id != 0 {
		t.Fatalf("fallback Next() = %d, %v, want user-session fallback", id, ok)
	}
	empty := NewUploadRotationState(nil, nil)
	if id, ok := empty.Next(); ok || id != 0 {
		t.Fatalf("empty Next() = %d, %v", id, ok)
	}
}
