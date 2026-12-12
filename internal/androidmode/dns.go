package androidmode

import (
	"context"
	"log/slog"
	"net"
	"strings"
	"time"
)

// FallbackDNSServers are tried (UDP then TCP, port 53) when the on-device DNS
// servers from ConnectivityManager are missing or unreachable. Android images
// ship without /etc/resolv.conf, so Go's stock resolver cannot bootstrap.
var FallbackDNSServers = []string{"1.1.1.1:53", "8.8.8.8:53", "9.9.9.9:53"}

// defaultDNSPort is appended to bare IPs from TELDRIVE_DNS_SERVERS.
const defaultDNSPort = "53"

// dialTimeout bounds each DNS server connection attempt.
const dialTimeout = 5 * time.Second

// dialContextFunc mirrors net.Dialer.DialContext so tests can substitute it.
type dialContextFunc func(ctx context.Context, network, address string) (net.Conn, error)

// ParseDNSServers normalizes TELDRIVE_DNS_SERVERS into "ip:port" addresses.
// Accepts comma and/or whitespace separation, bare IPs ("10.0.0.1"), IPv6 in
// brackets, and explicit ports ("[fd00::1]:53"). Invalid entries are dropped.
func ParseDNSServers(raw string) []string {
	fields := strings.FieldsFunc(raw, func(r rune) bool {
		return r == ',' || r == ' ' || r == '\t' || r == '\n' || r == ';'
	})
	servers := make([]string, 0, len(fields))
	seen := make(map[string]bool, len(fields))
	for _, field := range fields {
		address := normalizeDNSAddress(field)
		if address == "" || seen[address] {
			continue
		}
		seen[address] = true
		servers = append(servers, address)
	}
	return servers
}

func normalizeDNSAddress(raw string) string {
	address := strings.TrimSpace(raw)
	if address == "" {
		return ""
	}
	if host, port, err := net.SplitHostPort(address); err == nil {
		if ip := net.ParseIP(host); ip == nil {
			return ""
		}
		if strings.TrimSpace(port) == "" {
			port = defaultDNSPort
		}
		return net.JoinHostPort(host, port)
	}
	if ip := net.ParseIP(address); ip != nil {
		return net.JoinHostPort(address, defaultDNSPort)
	}
	return ""
}

// SetDefaultResolver installs a PreferGo resolver that dials the given servers
// in order, falling back to FallbackDNSServers. Each dialer tries UDP first and
// retries the same server over TCP (some resolvers block UDP fragments).
func SetDefaultResolver(servers []string, logger *slog.Logger) {
	net.DefaultResolver = NewResolver(servers, nil, logger)
}

// NewResolver builds the Android-safe resolver. dial may be nil (uses
// net.Dialer); tests inject a recording dialer.
func NewResolver(servers []string, dial dialContextFunc, logger *slog.Logger) *net.Resolver {
	if logger == nil {
		logger = slog.Default()
	}
	ordered := make([]string, 0, len(servers)+len(FallbackDNSServers))
	seen := make(map[string]bool, len(servers)+len(FallbackDNSServers))
	for _, address := range append(append([]string{}, servers...), FallbackDNSServers...) {
		address = strings.TrimSpace(address)
		if address == "" || seen[address] {
			continue
		}
		seen[address] = true
		ordered = append(ordered, address)
	}
	if dial == nil {
		dialer := &net.Dialer{Timeout: dialTimeout}
		dial = dialer.DialContext
	}
	return &net.Resolver{
		PreferGo: true,
		Dial: func(ctx context.Context, network, _ string) (net.Conn, error) {
			var lastErr error
			for _, address := range ordered {
				transport := network
				if transport == "" || (!strings.HasPrefix(transport, "udp") && !strings.HasPrefix(transport, "tcp")) {
					transport = "udp"
				}
				conn, err := dial(ctx, transport, address)
				if err == nil {
					return conn, nil
				}
				lastErr = err
				logger.Debug("androidmode.dns.server_failed", "server", address, "network", transport, "error", err)
				// Retry the same server over TCP before moving on.
				if transport == "udp" {
					conn, err = dial(ctx, "tcp", address)
					if err == nil {
						return conn, nil
					}
					lastErr = err
					logger.Debug("androidmode.dns.server_failed", "server", address, "network", "tcp", "error", err)
				}
			}
			if lastErr == nil {
				lastErr = &net.DNSError{Err: "no DNS servers configured", IsNotFound: false}
			}
			return nil, lastErr
		},
	}
}

// ResolverDialTargets returns the exact addresses, in order, that the resolver
// will dial. Used by tests and by the readiness diagnostics endpoint.
func ResolverDialTargets(servers []string) []string {
	ordered := make([]string, 0, len(servers)+len(FallbackDNSServers))
	seen := make(map[string]bool)
	for _, address := range append(append([]string{}, servers...), FallbackDNSServers...) {
		if address == "" || seen[address] {
			continue
		}
		seen[address] = true
		ordered = append(ordered, address)
	}
	return ordered
}
