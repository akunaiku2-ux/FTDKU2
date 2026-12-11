package androidmode

import (
	"context"
	"errors"
	"regexp"
	"strconv"
	"strings"
	"time"
)

// BotStatus is the verification state reported to the Android Bot Pool
// Manager (Settings -> Transfer Bots).
type BotStatus string

const (
	// BotAdminReady: token valid, bot present in every requested channel with
	// admin rights that allow posting/uploading.
	BotAdminReady BotStatus = "Admin Ready"
	// BotNotInChannel: the bot is not a member of at least one channel.
	BotNotInChannel BotStatus = "Not in Channel"
	// BotMissingAdminRights: member but not admin (or admin without
	// post/upload rights).
	BotMissingAdminRights BotStatus = "Missing Admin Rights"
	// BotInvalidToken: malformed token or Telegram rejected it.
	BotInvalidToken BotStatus = "Invalid Token"
	// BotCooldown: a FLOOD_WAIT/429 cooldown is still active for this bot.
	BotCooldown BotStatus = "Cooldown"
)

// BotIdentity is the resolved identity of a bot token.
type BotIdentity struct {
	ID       int64  `json:"id"`
	Username string `json:"username"`
}

// ChannelCheck describes one channel-membership/admin lookup result.
type ChannelCheck struct {
	ChannelID int64 `json:"channelId"`
	Member    bool  `json:"member"`
	Admin     bool  `json:"admin"`
	CanUpload bool  `json:"canUpload"`
}

// BotVerifyResult is the API response payload of POST /api/users/bots/verify.
type BotVerifyResult struct {
	Token    string         `json:"token"`
	Status   BotStatus      `json:"status"`
	Bot      *BotIdentity   `json:"bot,omitempty"`
	Channels []ChannelCheck `json:"channels,omitempty"`
	// RetryAfter is set with BotCooldown (seconds).
	RetryAfter int `json:"retryAfter,omitempty"`
	Detail     string `json:"detail,omitempty"`
}

// BotVerifyTransport abstracts Telegram access so the classification logic is
// fully unit-testable. The production adapter (internal/app) resolves bots via
// gotd and checks channel participants with the bot's own session.
type BotVerifyTransport interface {
	// ResolveBot authenticates the token and returns the bot identity.
	ResolveBot(ctx context.Context, token string) (BotIdentity, error)
	// CheckChannel reports membership/admin/upload rights of the bot behind
	// token in the given channel.
	CheckChannel(ctx context.Context, token string, botID, channelID int64) (ChannelCheck, error)
}

// ErrInvalidToken is wrapped for malformed or rejected tokens.
var ErrInvalidToken = errors.New("invalid bot token")

// tokenPattern matches Telegram bot tokens: numeric id, colon, 35 chars of
// the URL-safe alphabet (older/newer tokens may vary slightly, so allow 25+).
var tokenPattern = regexp.MustCompile(`^\d{5,}:[A-Za-z0-9_-]{25,}$`)

// ValidBotToken reports whether the token has Telegram's bot-token shape.
func ValidBotToken(token string) bool {
	return tokenPattern.MatchString(strings.TrimSpace(token))
}

// BotIDFromToken extracts the numeric bot id from a well-formed token.
func BotIDFromToken(token string) (int64, error) {
	clean := strings.TrimSpace(token)
	if !ValidBotToken(clean) {
		return 0, ErrInvalidToken
	}
	id, err := strconv.ParseInt(strings.SplitN(clean, ":", 2)[0], 10, 64)
	if err != nil || id <= 0 {
		return 0, ErrInvalidToken
	}
	return id, nil
}

// BotVerifier classifies bot tokens for the Bot Pool Manager, enforcing
// FLOOD_WAIT cooldowns before spending Telegram requests.
type BotVerifier struct {
	transport BotVerifyTransport
	now       func() time.Time
	cooldowns map[int64]time.Time
}

// NewBotVerifier builds a verifier; now may be nil (time.Now).
func NewBotVerifier(transport BotVerifyTransport, now func() time.Time) *BotVerifier {
	if now == nil {
		now = time.Now
	}
	return &BotVerifier{
		transport: transport,
		now:       now,
		cooldowns: make(map[int64]time.Time),
	}
}

// RecordFloodWait starts a cooldown for the bot (called from upload rotation
// when Telegram answers 429/FLOOD_WAIT).
func (v *BotVerifier) RecordFloodWait(botID int64, until time.Time) {
	if botID <= 0 {
		return
	}
	if existing, ok := v.cooldowns[botID]; !ok || until.After(existing) {
		v.cooldowns[botID] = until
	}
}

// CooldownRemaining reports the active cooldown for a bot (0 when clear).
func (v *BotVerifier) CooldownRemaining(botID int64) time.Duration {
	until, ok := v.cooldowns[botID]
	if !ok {
		return 0
	}
	if remaining := until.Sub(v.now()); remaining > 0 {
		return remaining
	}
	delete(v.cooldowns, botID)
	return 0
}

// Verify classifies one token against the requested storage channels.
func (v *BotVerifier) Verify(ctx context.Context, token string, channelIDs []int64) BotVerifyResult {
	clean := strings.TrimSpace(token)
	result := BotVerifyResult{Token: maskToken(clean)}
	if !ValidBotToken(clean) {
		result.Status = BotInvalidToken
		result.Detail = "token does not match Telegram's <botId>:<secret> shape"
		return result
	}
	botID, err := BotIDFromToken(clean)
	if err != nil {
		result.Status = BotInvalidToken
		result.Detail = err.Error()
		return result
	}
	if remaining := v.CooldownRemaining(botID); remaining > 0 {
		result.Status = BotCooldown
		result.RetryAfter = int(remaining.Seconds()) + 1
		result.Detail = "FLOOD_WAIT cooldown active"
		return result
	}
	identity, err := v.transport.ResolveBot(ctx, clean)
	if err != nil {
		result.Status = BotInvalidToken
		result.Detail = sanitizeError(err)
		return result
	}
	result.Bot = &identity
	if identity.ID == 0 {
		identity.ID = botID
		result.Bot = &identity
	}
	// Cooldowns are recorded against the resolved bot identity (upload
	// rotation keys them that way); check it too when it differs from the
	// parsed token id.
	if identity.ID != botID {
		if remaining := v.CooldownRemaining(identity.ID); remaining > 0 {
			result.Status = BotCooldown
			result.RetryAfter = int(remaining.Seconds()) + 1
			result.Detail = "FLOOD_WAIT cooldown active"
			return result
		}
	}
	if len(channelIDs) == 0 {
		result.Status = BotAdminReady
		result.Detail = "no channels requested; token verified"
		return result
	}
	allMember := true
	allAdmin := true
	for _, channelID := range channelIDs {
		check, err := v.transport.CheckChannel(ctx, clean, identity.ID, channelID)
		if err != nil {
			check = ChannelCheck{ChannelID: channelID}
		}
		result.Channels = append(result.Channels, check)
		if !check.Member {
			allMember = false
			allAdmin = false
			continue
		}
		if !check.Admin || !check.CanUpload {
			allAdmin = false
		}
	}
	switch {
	case allAdmin:
		result.Status = BotAdminReady
	case !allMember:
		result.Status = BotNotInChannel
		result.Detail = "bot is not a member of every requested channel"
	default:
		result.Status = BotMissingAdminRights
		result.Detail = "bot needs admin rights with upload permission in every channel"
	}
	return result
}

// maskToken keeps the bot id visible but hides the secret in results/logs.
func maskToken(token string) string {
	parts := strings.SplitN(strings.TrimSpace(token), ":", 2)
	if len(parts) != 2 || parts[1] == "" {
		return "***"
	}
	return parts[0] + ":***"
}

// sanitizeError strips anything token-like from transport errors before they
// reach logs or API responses.
var tokenLike = regexp.MustCompile(`\d{5,}:[A-Za-z0-9_-]{10,}`)

func sanitizeError(err error) string {
	if err == nil {
		return ""
	}
	message := tokenLike.ReplaceAllString(err.Error(), "<token>")
	return message
}

// UploadRotationState tracks which bot is next and who is cooling down. The
// upload path consults this instead of hammering Telegram during FLOOD_WAIT.
type UploadRotationState struct {
	bots    []int64
	next    int
	cooling map[int64]time.Time
	now     func() time.Time
}

// NewUploadRotationState seeds rotation with the verified bot ids.
func NewUploadRotationState(bots []int64, now func() time.Time) *UploadRotationState {
	if now == nil {
		now = time.Now
	}
	return &UploadRotationState{bots: append([]int64{}, bots...), cooling: make(map[int64]time.Time), now: now}
}

// Next returns the next usable bot id and whether it is a bot (false means
// fall back to the user session).
func (s *UploadRotationState) Next() (int64, bool) {
	if len(s.bots) == 0 {
		return 0, false
	}
	for range s.bots {
		botID := s.bots[s.next%len(s.bots)]
		s.next++
		if until, ok := s.cooling[botID]; ok {
			if s.now().Before(until) {
				continue
			}
			delete(s.cooling, botID)
		}
		return botID, true
	}
	return 0, false
}

// MarkFloodWait cools a bot down until the given time.
func (s *UploadRotationState) MarkFloodWait(botID int64, until time.Time) {
	s.cooling[botID] = until
}
