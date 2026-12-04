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
	"crypto/sha256"
	"encoding/base64"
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
)

// setTurnIssuer configures the issuer: "" = off, "auto" = http://<peer host>:56000, else a base URL.
func setTurnIssuer(spec, peer, password, deviceID string) {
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
	issuerMu.Lock()
	issuerBase, issuerPassword, issuerDevice = base, password, deviceID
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
	ctx, cancel := context.WithTimeout(ctx, 15*time.Second)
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
		return "", "", nil, fmt.Errorf("issuer: challenge: %w", err)
	}
	var ch struct{ Nonce string }
	if json.Unmarshal(b, &ch) != nil || ch.Nonce == "" {
		return "", "", nil, fmt.Errorf("issuer: challenge: bad answer")
	}
	keySum := sha256.Sum256([]byte("WDTT-PROFILE-ID-v1\x00" + issuerPassword))
	mac := hmac.New(sha256.New, []byte(issuerPassword))
	mac.Write([]byte("turn\n" + issuerDevice + "\n" + ch.Nonce))
	b, err = post("/api/turn/creds", neturl.Values{
		"device_id": {issuerDevice}, "nonce": {ch.Nonce},
		"key_id": {hex.EncodeToString(keySum[:])}, "proof": {hex.EncodeToString(mac.Sum(nil))},
	})
	if err != nil {
		return "", "", nil, fmt.Errorf("issuer: creds: %w", err)
	}
	var sealed struct{ N, C string }
	if json.Unmarshal(b, &sealed) != nil {
		return "", "", nil, fmt.Errorf("issuer: creds: bad answer")
	}
	n, err1 := base64.StdEncoding.DecodeString(sealed.N)
	c, err2 := base64.StdEncoding.DecodeString(sealed.C)
	if err1 != nil || err2 != nil {
		return "", "", nil, fmt.Errorf("issuer: creds: bad answer")
	}
	kmac := hmac.New(sha256.New, []byte(issuerPassword))
	kmac.Write([]byte("WDTT-TURN-v1\n" + ch.Nonce))
	block, err := aes.NewCipher(kmac.Sum(nil))
	if err != nil {
		return "", "", nil, err
	}
	gcm, err := cipher.NewGCM(block)
	if err != nil || len(n) != gcm.NonceSize() {
		return "", "", nil, fmt.Errorf("issuer: creds: bad answer")
	}
	plain, err := gcm.Open(nil, n, c, nil)
	if err != nil {
		return "", "", nil, fmt.Errorf("issuer: creds: cannot open")
	}
	var creds turnCredsPayload
	if json.Unmarshal(plain, &creds) != nil || creds.User == "" || creds.Pass == "" || len(creds.URLs) == 0 {
		return "", "", nil, fmt.Errorf("issuer: creds: empty")
	}
	injectTurnCreds(link, creds.User, creds.Pass, creds.URLs)
	log.Printf("[STREAM %d] [Issuer] TURN creds from our server (urls=%d)", streamID, len(creds.URLs))
	if u, p, urls, ok := getInjectedTurnCreds(link); ok {
		return u, p, urls, nil
	}
	return creds.User, creds.Pass, turnURLsToAddresses(creds.URLs), nil
}
