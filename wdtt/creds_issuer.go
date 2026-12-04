package wdtt

// АнтиБС, first choice for OK calls: TURN credentials issued by our wdtt-server, which joins the call
// under its own accounts (wdtt-server/turn_issuer.go). The password never travels: the request is
// signed like the server's profile API (challenge nonce, HMAC proof) and the answer is sealed with a key
// derived from the password. When the server has nothing to give, the OK guest join and then the
// user's own sign-in follow as before.

import (
	"context"
	"crypto/aes"
	"crypto/cipher"
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha256"
	"encoding/base32"
	"encoding/base64"
	"encoding/binary"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"io"
	"log"
	"net"
	"net/http"
	neturl "net/url"
	"strings"
	"sync"
	"time"
)

var (
	issuerMu       sync.Mutex // one request at a time: all workers of a start share the answer
	issuerBase     string
	issuerPassword string
	issuerDevice   string
	issuerDNSZone  string // the server's own DNS zone for white-list networks ("" = none)
	// a failed ask is remembered for a minute: the other workers of this start go straight to the
	// fallback instead of each waiting out the same HTTP + DNS timeouts one after another
	issuerFailedAt  time.Time
	issuerFailedErr error
)

// setTurnIssuer configures the issuer: "" = off, "auto" = http://<peer host>:56000, else a base URL.
// dnsTemplate is the issuer's DNS zone, "{ip}" = the peer's IPv4 with dashes ("" = no DNS path).
func setTurnIssuer(spec, dnsTemplate, peer, password, deviceID string) {
	spec = strings.TrimSpace(spec)
	base := ""
	switch {
	case spec == "":
	case spec == "auto":
		if host, _, err := net.SplitHostPort(strings.TrimSpace(peer)); err == nil && host != "" {
			base = "http://" + net.JoinHostPort(host, "56000")
		}
	case strings.HasPrefix(spec, "http://") || strings.HasPrefix(spec, "https://"):
		base = strings.TrimRight(spec, "/")
	}
	zone := ""
	if t := strings.Trim(strings.TrimSpace(dnsTemplate), "."); t != "" && base != "" {
		host, _, _ := net.SplitHostPort(strings.TrimSpace(peer))
		if ip := net.ParseIP(host); strings.Contains(t, "{ip}") && ip != nil && ip.To4() != nil {
			zone = strings.ReplaceAll(t, "{ip}", strings.ReplaceAll(ip.String(), ".", "-"))
		} else if !strings.Contains(t, "{ip}") {
			zone = t
		}
	}
	issuerMu.Lock()
	issuerBase, issuerPassword, issuerDevice, issuerDNSZone = base, password, deviceID, zone
	issuerFailedErr = nil
	issuerMu.Unlock()
}

// getIssuerTurnCreds asks our server for TURN credentials and parks them for link (injected creds,
// accountCredsLifetime), so the other workers of this start reuse them without asking again.
func getIssuerTurnCreds(ctx context.Context, link string, streamID int) (string, string, []string, error) {
	issuerMu.Lock()
	defer issuerMu.Unlock()
	if issuerBase == "" {
		return "", "", nil, fmt.Errorf("issuer: off")
	}
	if u, p, urls, ok := getInjectedTurnCreds(link); ok {
		return u, p, urls, nil
	}
	if issuerFailedErr != nil && time.Since(issuerFailedAt) < time.Minute {
		return "", "", nil, issuerFailedErr
	}
	creds, err := issuerOverHTTP(ctx)
	if err != nil && issuerDNSZone != "" {
		// White-list networks: the server's IP is unreachable, but DNS still resolves.
		log.Printf("[STREAM %d] [Issuer] %v — trying DNS", streamID, err)
		creds, err = issuerOverDNS(ctx)
	}
	if err != nil {
		if ctx.Err() == nil { // a cancelled start is not the server's failure
			issuerFailedAt, issuerFailedErr = time.Now(), err
		}
		return "", "", nil, err
	}
	issuerFailedErr = nil
	injectTurnCreds(link, creds.User, creds.Pass, creds.URLs)
	log.Printf("[STREAM %d] [Issuer] TURN creds from our server (urls=%d)", streamID, len(creds.URLs))
	if u, p, urls, ok := getInjectedTurnCreds(link); ok {
		return u, p, urls, nil
	}
	return creds.User, creds.Pass, turnURLsToAddresses(creds.URLs), nil
}

func issuerOverHTTP(ctx context.Context) (*turnCredsPayload, error) {
	ctx, cancel := context.WithTimeout(ctx, 8*time.Second)
	defer cancel()
	client := &http.Client{}
	post := func(path string, form neturl.Values) ([]byte, error) {
		req, err := http.NewRequestWithContext(ctx, "POST", issuerBase+path, strings.NewReader(form.Encode()))
		if err != nil {
			return nil, err
		}
		req.Header.Set("Content-Type", "application/x-www-form-urlencoded")
		resp, err := client.Do(req)
		if err != nil {
			return nil, err
		}
		defer resp.Body.Close()
		b, err := io.ReadAll(io.LimitReader(resp.Body, 64<<10))
		if err != nil {
			return nil, err
		}
		if resp.StatusCode != http.StatusOK {
			return nil, fmt.Errorf("http %d", resp.StatusCode)
		}
		return b, nil
	}

	b, err := post("/api/profile/challenge", neturl.Values{})
	if err != nil {
		return nil, fmt.Errorf("issuer: challenge: %w", err)
	}
	var ch struct{ Nonce string }
	if json.Unmarshal(b, &ch) != nil || ch.Nonce == "" {
		return nil, fmt.Errorf("issuer: challenge: bad answer")
	}
	keySum := sha256.Sum256([]byte("WDTT-PROFILE-ID-v1\x00" + issuerPassword))
	mac := hmac.New(sha256.New, []byte(issuerPassword))
	mac.Write([]byte("turn\n" + issuerDevice + "\n" + ch.Nonce))
	b, err = post("/api/turn/creds", neturl.Values{
		"device_id": {issuerDevice}, "nonce": {ch.Nonce},
		"key_id": {hex.EncodeToString(keySum[:])}, "proof": {hex.EncodeToString(mac.Sum(nil))},
	})
	if err != nil {
		return nil, fmt.Errorf("issuer: creds: %w", err)
	}
	var sealed struct{ N, C string }
	if json.Unmarshal(b, &sealed) != nil {
		return nil, fmt.Errorf("issuer: creds: bad answer")
	}
	n, err1 := base64.StdEncoding.DecodeString(sealed.N)
	c, err2 := base64.StdEncoding.DecodeString(sealed.C)
	if err1 != nil || err2 != nil {
		return nil, fmt.Errorf("issuer: creds: bad answer")
	}
	kmac := hmac.New(sha256.New, []byte(issuerPassword))
	kmac.Write([]byte("WDTT-TURN-v1\n" + ch.Nonce))
	block, err := aes.NewCipher(kmac.Sum(nil))
	if err != nil {
		return nil, err
	}
	gcm, err := cipher.NewGCM(block)
	if err != nil || len(n) != gcm.NonceSize() {
		return nil, fmt.Errorf("issuer: creds: bad answer")
	}
	plain, err := gcm.Open(nil, n, c, nil)
	if err != nil {
		return nil, fmt.Errorf("issuer: creds: cannot open")
	}
	return parseIssuerCreds(plain)
}

func parseIssuerCreds(plain []byte) (*turnCredsPayload, error) {
	var creds turnCredsPayload
	if json.Unmarshal(plain, &creds) != nil || creds.User == "" || creds.Pass == "" || len(creds.URLs) == 0 {
		return nil, fmt.Errorf("issuer: creds: empty")
	}
	return &creds, nil
}

// issuerOverDNS: the same request as a TXT query to the server's own zone (wdtt-server/turn_dns.go).
func issuerOverDNS(ctx context.Context) (*turnCredsPayload, error) {
	ctx, cancel := context.WithTimeout(ctx, 12*time.Second)
	defer cancel()
	payload := make([]byte, 41)
	payload[0] = 1
	binary.BigEndian.PutUint32(payload[1:5], uint32(time.Now().Unix()))
	if _, err := rand.Read(payload[5:9]); err != nil {
		return nil, err
	}
	tag := hex.EncodeToString(payload[1:9])
	keySum := sha256.Sum256([]byte("WDTT-PROFILE-ID-v1\x00" + issuerPassword))
	copy(payload[9:25], keySum[:16])
	mac := hmac.New(sha256.New, []byte(issuerPassword))
	mac.Write([]byte("turn-dns\n" + tag))
	copy(payload[25:41], mac.Sum(nil)[:16])
	b32 := strings.ToLower(base32.StdEncoding.WithPadding(base32.NoPadding).EncodeToString(payload))
	var labels []string
	for len(b32) > 60 {
		labels = append(labels, b32[:60])
		b32 = b32[60:]
	}
	labels = append(labels, b32)
	txts, err := net.DefaultResolver.LookupTXT(ctx, strings.Join(labels, ".")+"."+issuerDNSZone+".")
	if err != nil {
		return nil, fmt.Errorf("issuer: dns: %w", err)
	}
	ans := strings.Join(txts, "")
	if e, ok := strings.CutPrefix(ans, "e:"); ok {
		return nil, fmt.Errorf("issuer: dns: %s", e)
	}
	raw, err := base64.StdEncoding.DecodeString(strings.TrimPrefix(ans, "ok:"))
	if err != nil || len(raw) < 13 {
		return nil, fmt.Errorf("issuer: dns: bad answer")
	}
	kmac := hmac.New(sha256.New, []byte(issuerPassword))
	kmac.Write([]byte("WDTT-TURN-v1\n" + tag))
	block, err := aes.NewCipher(kmac.Sum(nil))
	if err != nil {
		return nil, err
	}
	gcm, err := cipher.NewGCM(block)
	if err != nil {
		return nil, err
	}
	plain, err := gcm.Open(nil, raw[:gcm.NonceSize()], raw[gcm.NonceSize():], nil)
	if err != nil {
		return nil, fmt.Errorf("issuer: dns: cannot open")
	}
	return parseIssuerCreds(plain)
}
