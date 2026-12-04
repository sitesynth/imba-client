package wdtt

// АнтиБС via an OK.ru call: OK still lets a guest join a call by link without any login (VK closed
// anonymous joins on 02.12.2026, error "anonymous calls are disabled"). It is the same request the
// ok.ru/joincall page makes when you press "Join as a guest": the answer already carries the call's
// iceServers, with the TURN server, username and credential. Two plain HTTP requests, no browser.

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"html"
	"io"
	"log"
	neturl "net/url"
	"os"
	"regexp"
	"strings"
	"sync"

	fhttp "github.com/bogdanfinn/fhttp"
	tlsclient "github.com/bogdanfinn/tls-client"
	"github.com/bogdanfinn/tls-client/profiles"
)

const (
	okLinkPrefix     = "ok:"
	okDefaultPageURL = "https://ok.ru/joincall/{link}"
	okDefaultJoinURL = "https://ok.ru/dk?cmd=VideoChatCall&st.call.link={link}&st.call.dir=JOINING&st.call.ft=CALL_AUDIO&st.cmd=anonymJoinCall&st.location=landing_anonym"
	okUserAgent      = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/146.0.0.0 Safari/537.36"
)

var (
	okLinksMu sync.RWMutex
	okLinks   = map[string]struct{}{}
	// okPageURL / okJoinURL are the guest-join requests, {link} = the call id. The host can override them
	// from its remote config (АнтиБС) so a change on OK's side needs no new build.
	okPageURL = okDefaultPageURL
	okJoinURL = okDefaultJoinURL
	// okFallbackVK is the VK call used when the OK guest join fails: account mode only, i.e. with
	// the VK sign-in the user made in Settings → АнтиБС.
	okFallbackVK string
	okActiveCall string

	okConversationRe = regexp.MustCompile(`data-conversation-by-link="([^"]+)"`)
)

// setOKLinks marks the call links (comma/space/newline separated, bare ids or ok.ru/joincall URLs)
// that are OK calls. A hash in VKHashes written as https://ok.ru/joincall/<id> is an OK call anyway.
func setOKLinks(raw, pageURL, joinURL, fallbackVK string) {
	set := map[string]struct{}{}
	for _, l := range ParseHashes(raw) {
		set[strings.TrimPrefix(l, okLinkPrefix)] = struct{}{}
	}
	okLinksMu.Lock()
	okLinks = set
	okPageURL = okURLOr(pageURL, okDefaultPageURL)
	okJoinURL = okURLOr(joinURL, okDefaultJoinURL)
	okFallbackVK = ""
	for _, h := range ParseHashes(fallbackVK) {
		if !strings.HasPrefix(h, okLinkPrefix) {
			okFallbackVK = h
			break
		}
	}
	okLinksMu.Unlock()
}

// okURLOr keeps a configured template only when it is https on ok.ru and has the {link} slot.
func okURLOr(v, def string) string {
	v = strings.TrimSpace(v)
	u, err := neturl.Parse(strings.ReplaceAll(v, "{link}", "x"))
	if v == "" || err != nil || u.Scheme != "https" || u.User != nil || !strings.Contains(v, "{link}") ||
		(u.Hostname() != "ok.ru" && !strings.HasSuffix(u.Hostname(), ".ok.ru")) {
		return def
	}
	return v
}

// okCallID returns the OK call id when link is an OK call ("ok:<id>" or listed in ok_links).
func okCallID(link string) (string, bool) {
	if id, ok := strings.CutPrefix(link, okLinkPrefix); ok && id != "" {
		return id, true
	}
	okLinksMu.RLock()
	_, ok := okLinks[link]
	okLinksMu.RUnlock()
	return link, ok
}

type okIceServer struct {
	URLs       []string `json:"urls"`
	Username   string   `json:"username"`
	Credential string   `json:"credential"`
}

// getOKGuestCreds joins the OK call as a guest and returns its TURN credentials.
func getOKGuestCreds(ctx context.Context, callID string, streamID int) (string, string, []string, error) {
	if os.Getenv("WDTT_OK_DISABLED") == "1" {
		// Debug: behave as if OK closed guest joins too, to exercise the VK sign-in fallback.
		return "", "", nil, fmt.Errorf("OK guest: disabled by WDTT_OK_DISABLED=1")
	}
	client, err := tlsclient.NewHttpClient(tlsclient.NewNoopLogger(),
		tlsclient.WithTimeoutSeconds(20),
		tlsclient.WithClientProfile(profiles.Chrome_146),
		tlsclient.WithCookieJar(tlsclient.NewCookieJar()),
	)
	if err != nil {
		return "", "", nil, fmt.Errorf("OK guest: tls client: %w", err)
	}
	okLinksMu.RLock()
	pageTpl, joinTpl := okPageURL, okJoinURL
	okLinksMu.RUnlock()
	page := strings.ReplaceAll(pageTpl, "{link}", neturl.PathEscape(callID))

	do := func(method, url, body string) (string, error) {
		req, err := fhttp.NewRequestWithContext(ctx, method, url, bytes.NewBufferString(body))
		if err != nil {
			return "", err
		}
		req.Header.Set("User-Agent", okUserAgent)
		req.Header.Set("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.8")
		if method == "POST" {
			req.Header.Set("Content-Type", "application/x-www-form-urlencoded")
			req.Header.Set("X-Requested-With", "XMLHttpRequest")
			req.Header.Set("Origin", "https://ok.ru")
			req.Header.Set("Referer", page)
		}
		resp, err := client.Do(req)
		if err != nil {
			return "", err
		}
		defer resp.Body.Close()
		b, err := io.ReadAll(io.LimitReader(resp.Body, 4<<20))
		if err != nil {
			return "", err
		}
		if resp.StatusCode >= 400 {
			return "", fmt.Errorf("http %d", resp.StatusCode)
		}
		return string(b), nil
	}

	// 1) the invitation page: sets the guest session cookies.
	if _, err := do("GET", page, ""); err != nil {
		return "", "", nil, fmt.Errorf("OK guest: joincall page: %w", err)
	}
	// 2) "Join as a guest".
	joinURL := strings.ReplaceAll(joinTpl, "{link}", neturl.QueryEscape(callID))
	body, err := do("POST", joinURL, "st.call.anonymName="+neturl.QueryEscape(generateName()))
	if err != nil {
		return "", "", nil, fmt.Errorf("OK guest: anonymJoinCall: %w", err)
	}
	m := okConversationRe.FindStringSubmatch(body)
	if m == nil {
		return "", "", nil, &CallUnavailableError{Code: 0, Message: "OK: звонок не найден или гостевой вход закрыт"}
	}
	var conv struct {
		IceServers []okIceServer `json:"iceServers"`
	}
	if err := json.Unmarshal([]byte(html.UnescapeString(m[1])), &conv); err != nil {
		return "", "", nil, fmt.Errorf("OK guest: conversation json: %w", err)
	}
	for _, s := range conv.IceServers {
		var turn []string
		for _, u := range s.URLs {
			if strings.HasPrefix(u, "turn:") || strings.HasPrefix(u, "turns:") {
				turn = append(turn, u)
			}
		}
		if len(turn) > 0 && s.Username != "" && s.Credential != "" {
			addrs := turnURLsToAddresses(turn)
			log.Printf("[STREAM %d] [OK Auth] Guest join ok (call=%s…, turn=%d)", streamID, shortLink(callID), len(addrs))
			return s.Username, s.Credential, addrs, nil
		}
	}
	return "", "", nil, fmt.Errorf("OK guest: missing turn_server in iceServers")
}

// getOKCreds is the АнтиБС path: TURN credentials from our server's accounts (creds_issuer.go), and
// when it has none, the user's own sign-in (account mode): the host answers with an OK call token
// (the OK call itself is joined) or a VK one (the location's VK call, okFallbackVK). OK closed guest
// joins, so getOKGuestCreds is no longer tried.
func getOKCreds(ctx context.Context, callID string, streamID int) (string, string, []string, error) {
	u, p, addrs, err := getIssuerTurnCreds(ctx, okLinkPrefix+callID, streamID)
	if err == nil {
		return u, p, addrs, nil
	}
	if getVkAuthMode() != "account" {
		return "", "", nil, err
	}
	log.Printf("[STREAM %d] [Issuer] %v — asking for the user's VK/OK sign-in", streamID, err)
	okLinksMu.Lock()
	okActiveCall = callID
	link := okFallbackVK
	okLinksMu.Unlock()
	if link == "" {
		link = okLinkPrefix + callID
	}
	return fetchAccountVkCreds(ctx, link, streamID)
}

// activeOKCall is the OK call the user's OK sign-in joins (set by getOKCreds).
func activeOKCall() string {
	okLinksMu.RLock()
	defer okLinksMu.RUnlock()
	return okActiveCall
}
