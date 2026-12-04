package wdtt

import (
	"context"
	"net"
	"os"
	"testing"
)

// WDTT_ISSUER=http://host:56000 WDTT_PASSWORD=… go test -run TestIssuerLive ./ (skipped otherwise).
func TestIssuerLive(t *testing.T) {
	base, pw := os.Getenv("WDTT_ISSUER"), os.Getenv("WDTT_PASSWORD")
	if base == "" || pw == "" {
		t.Skip("WDTT_ISSUER / WDTT_PASSWORD not set")
	}
	if dns := os.Getenv("WDTT_DNS_SERVER"); dns != "" {
		net.DefaultResolver = &net.Resolver{PreferGo: true, Dial: func(ctx context.Context, _, _ string) (net.Conn, error) {
			return (&net.Dialer{}).DialContext(ctx, "udp", dns)
		}}
	}
	setTurnIssuer(base, os.Getenv("WDTT_ISSUER_DNS"), os.Getenv("WDTT_PEER"), pw, "issuer-test")
	u, p, urls, err := getIssuerTurnCreds(context.Background(), "ok:test", 0)
	if err != nil {
		t.Fatalf("issuer: %v", err)
	}
	t.Logf("ok: user=%d chars, pass=%d chars, urls=%v", len(u), len(p), urls)
}
