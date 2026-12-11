package app

import (
	"context"
	"fmt"
	"strings"

	"github.com/gotd/td/session"
	"github.com/gotd/td/telegram/query"
	"github.com/gotd/td/tg"

	"github.com/tgdrive/teldrive/v2/internal/androidmode"
	"github.com/tgdrive/teldrive/v2/internal/bots"
	"github.com/tgdrive/teldrive/v2/internal/telegramstore"
)

// telegramBotAdminVerifier is the production botAdminVerifier. It resolves the
// token with a short-lived client authenticated AS the bot (same technique as
// botgateway.GotdVerifier) and checks the bot's own channel participant record
// via channels.getParticipant(InputUserSelf), so no user access hashes leak
// into the flow and nothing touches the Neon schema.
type telegramBotAdminVerifier struct {
	factory  *telegramstore.Factory
	verifier *androidmode.BotVerifier
}

// newTelegramBotAdminVerifier wires the gotd-backed verifier used by
// POST /api/users/bots/verify.
func newTelegramBotAdminVerifier(factory *telegramstore.Factory) *telegramBotAdminVerifier {
	transport := &botSessionTransport{factory: factory}
	return &telegramBotAdminVerifier{
		factory:  factory,
		verifier: androidmode.NewBotVerifier(transport, nil),
	}
}

// VerifyBot implements botAdminVerifier. Channel checks run against the bot's
// own Telegram session; cooldowns from upload FLOOD_WAITs short-circuit the
// call before any Telegram request is spent.
func (v *telegramBotAdminVerifier) VerifyBot(ctx context.Context, userID int64, token string, channelIDs []int64) (androidmode.BotVerifyResult, error) {
	_ = userID // identity is enforced by the route; the bot session carries the checks
	if v == nil || v.verifier == nil {
		return androidmode.BotVerifyResult{}, errBotVerificationUnavailable
	}
	return v.verifier.Verify(ctx, token, channelIDs), nil
}

// botSessionTransport implements androidmode.BotVerifyTransport with real
// Telegram sessions.
type botSessionTransport struct {
	factory *telegramstore.Factory
}

// runBotSession opens a short-lived client authenticated as the bot and gives
// fn the gotd API client plus the resolved identity.
func (t *botSessionTransport) runBotSession(ctx context.Context, token string, fn func(api *tg.Client, self *tg.User) error) (bots.Identity, error) {
	if t == nil || t.factory == nil {
		return bots.Identity{}, fmt.Errorf("telegram factory unavailable")
	}
	client, err := t.factory.New(&session.StorageMemory{})
	if err != nil {
		return bots.Identity{}, fmt.Errorf("create bot client: %w", err)
	}
	var identity bots.Identity
	err = client.Run(ctx, func(runCtx context.Context) error {
		if _, err := client.Auth().Bot(runCtx, token); err != nil {
			return err
		}
		self, err := client.Self(runCtx)
		if err != nil {
			return err
		}
		if self == nil || !self.Bot {
			return bots.ErrNotBot
		}
		identity = bots.Identity{ID: self.ID, Username: self.Username}
		return fn(client.API(), self)
	})
	if err != nil {
		return bots.Identity{}, fmt.Errorf("verify Telegram bot: %w", err)
	}
	return identity, nil
}

// ResolveBot proves the token works and returns the bot identity.
func (t *botSessionTransport) ResolveBot(ctx context.Context, token string) (androidmode.BotIdentity, error) {
	identity, err := t.runBotSession(ctx, token, func(*tg.Client, *tg.User) error { return nil })
	if err != nil {
		return androidmode.BotIdentity{}, err
	}
	return androidmode.BotIdentity{ID: identity.ID, Username: identity.Username}, nil
}

// CheckChannel resolves the bot's participant record in one channel. The
// channel access hash comes from the bot's own dialogs; the participant is the
// bot itself (InputUserSelf).
func (t *botSessionTransport) CheckChannel(ctx context.Context, token string, botID, channelID int64) (androidmode.ChannelCheck, error) {
	check := androidmode.ChannelCheck{ChannelID: channelID}
	_, err := t.runBotSession(ctx, token, func(api *tg.Client, self *tg.User) error {
		if self.ID != botID && botID != 0 {
			return fmt.Errorf("token resolves to bot %d, expected %d", self.ID, botID)
		}
		inputChannel, err := resolveChannelInput(ctx, api, channelID)
		if err != nil {
			// Not visible to the bot ⇒ not in channel; not a hard failure.
			return nil
		}
		participant, err := api.ChannelsGetParticipant(ctx, &tg.ChannelsGetParticipantRequest{
			Channel:     inputChannel,
			Participant: &tg.InputUserSelf{},
		})
		if err != nil {
			message := strings.ToUpper(err.Error())
			if strings.Contains(message, "NOT_PARTICIPANT") || strings.Contains(message, "PARTICIPANT_NOT") {
				return nil
			}
			return err
		}
		check.Member = true
		switch record := participant.GetParticipant().(type) {
		case *tg.ChannelParticipantCreator:
			_ = record
			check.Admin = true
			check.CanUpload = true
		case *tg.ChannelParticipantAdmin:
			check.Admin = true
			rights := record.GetAdminRights()
			check.CanUpload = rights.PostMessages
		default:
			check.Admin = false
			check.CanUpload = false
		}
		return nil
	})
	return check, err
}

// resolveChannelInput finds the channel in the bot's dialogs and builds the
// gotd input entity (same dialog-iteration pattern as
// telegramstore.GotdAccount.DiscoverChannels).
func resolveChannelInput(ctx context.Context, api *tg.Client, channelID int64) (*tg.InputChannel, error) {
	iterator := query.GetDialogs(api).BatchSize(100).Iter()
	for iterator.Next(ctx) {
		element := iterator.Value()
		peer, ok := element.Peer.(*tg.InputPeerChannel)
		if !ok || peer.ChannelID != channelID {
			continue
		}
		channel, ok := element.Entities.Channel(peer.ChannelID)
		if !ok {
			continue
		}
		return &tg.InputChannel{ChannelID: channel.ID, AccessHash: channel.AccessHash}, nil
	}
	if err := iterator.Err(); err != nil {
		return nil, fmt.Errorf("iterate bot dialogs: %w", err)
	}
	return nil, fmt.Errorf("channel %d not visible to bot", channelID)
}
