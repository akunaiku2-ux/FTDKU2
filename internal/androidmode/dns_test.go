package androidmode

import (
	"context"
	"errors"
	"net"
	"reflect"
	"testing"
)

type recordingDialer struct {
	attempts []string
	failAll  bool
	failSet  map[string]bool
}

func (d *recordingDialer) dial(_ context.Context, network, address string) (net.Conn, error) {
	d.attempts = append(d.attempts, network+" "+address)
	if d.failAll {
		return nil, errors.New("dial refused")
	}
	if d.failSet != nil && d.failSet[address] {
		return nil, errors.New("dial refused")
	}
	client, server := net.Pipe()
	_ = server
	return client, nil
}

func TestParseDNSServers(t *testing.T) {
	t.Parallel()
	cases := []struct {
		name string
		raw  string
		want []string
	}{
		{"empty", "", []string{}},
		{"single ip", "10.0.0.1", []string{"10.0.0.1:53"}},
		{"comma list", "10.0.0.1,8.8.4.4", []string{"10.0.0.1:53", "8.8.4.4:53"}},
		{"space list", "1.1.1.1  9.9.9.9", []string{"1.1.1.1:53", "9.9.9.9:53"}},
		{"explicit port", "10.0.0.1:5353", []string{"10.0.0.1:5353"}},
		{"ipv6 bare", "fd00::1", []string{"[fd00::1]:53"}},
		{"ipv6 port", "[fd00::1]:5353", []string{"[fd00::1]:5353"}},
		{"dedupe", "1.1.1.1,1.1.1.1", []string{"1.1.1.1:53"}},
		{"garbage dropped", "not-an-ip,1.1.1.1,also bad", []string{"1.1.1.1:53"}},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			t.Parallel()
			got := ParseDNSServers(tc.raw)
			if len(got) == 0 && len(tc.want) == 0 {
				return
			}
			if !reflect.DeepEqual(got, tc.want) {
				t.Fatalf("ParseDNSServers(%q) = %v, want %v", tc.raw, got, tc.want)
			}
		})
	}
}

func TestResolverDialTargetsOrder(t *testing.T) {
	t.Parallel()
	got := ResolverDialTargets([]string{"10.0.0.1:53", "1.1.1.1:53"})
	want := []string{"10.0.0.1:53", "1.1.1.1:53", "8.8.8.8:53", "9.9.9.9:53"}
	if !reflect.DeepEqual(got, want) {
		t.Fatalf("targets = %v, want %v", got, want)
	}
}

func TestResolverFallsBackToNextServer(t *testing.T) {
	t.Parallel()
	dialer := &recordingDialer{failSet: map[string]bool{"10.0.0.1:53": true}}
	resolver := NewResolver([]string{"10.0.0.1:53"}, dialer.dial, nil)
	conn, err := resolver.Dial(context.Background(), "udp", "ignored:53")
	if err != nil {
		t.Fatalf("Dial() error = %v", err)
	}
	defer conn.Close()
	want := []string{"udp 10.0.0.1:53", "tcp 10.0.0.1:53", "udp 1.1.1.1:53"}
	if !reflect.DeepEqual(dialer.attempts, want) {
		t.Fatalf("attempts = %v, want %v", dialer.attempts, want)
	}
}

func TestResolverRetriesTCPForSameServer(t *testing.T) {
	t.Parallel()
	dialer := &recordingDialer{failSet: map[string]bool{}}
	// Fail UDP for the first server, succeed on TCP.
	resolver := NewResolver([]string{"10.0.0.1:53"}, func(ctx context.Context, network, address string) (net.Conn, error) {
		if network == "udp" && address == "10.0.0.1:53" {
			dialer.attempts = append(dialer.attempts, network+" "+address)
			return nil, errors.New("udp blocked")
		}
		return dialer.dial(ctx, network, address)
	}, nil)
	conn, err := resolver.Dial(context.Background(), "udp", "ignored:53")
	if err != nil {
		t.Fatalf("Dial() error = %v", err)
	}
	defer conn.Close()
	last := dialer.attempts[len(dialer.attempts)-1]
	if last != "tcp 10.0.0.1:53" {
		t.Fatalf("last attempt = %q, want tcp retry of the first server", last)
	}
}

func TestResolverAllServersDown(t *testing.T) {
	t.Parallel()
	dialer := &recordingDialer{failAll: true}
	resolver := NewResolver(nil, dialer.dial, nil)
	if conn, err := resolver.Dial(context.Background(), "udp", "ignored:53"); err == nil {
		conn.Close()
		t.Fatal("Dial() succeeded with every server failing")
	}
	// Every configured target must be attempted (udp+tcp for udp requests).
	if len(dialer.attempts) != 2*len(FallbackDNSServers) {
		t.Fatalf("attempts = %d, want %d (udp+tcp per server)", len(dialer.attempts), 2*len(FallbackDNSServers))
	}
}
