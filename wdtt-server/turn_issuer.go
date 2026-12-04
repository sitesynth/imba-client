package main

// АнтиБС, server side: TURN credentials of a call joined under OUR accounts, so a client needs neither
// the OK guest join (closed by OK) nor its own VK/OK sign-in.
//
// The accounts and the call links live only here, in <config-dir>/turn_accounts.json, re-read when the
// file changes, so swapping an account or a call never needs a new client build:
//
//	{"accounts": [{"name": "ok1", "provider": "ok", "cookies": "<Cookie header of a signed-in ok.ru>",
//	               "link": "<this account's own OK call id, optional>"}],
//	 "links": ["<OK call id>", …]}   // for accounts without a link of their own
//
// Requests go round the accounts, so 10 accounts with 10 calls spread the clients over all ten.
//
// A client asks with the profile API's challenge (POST /api/profile/challenge → nonce) and
// POST /api/turn/creds (device_id, nonce, key_id, proof = HMAC(password, "turn\n"+device_id+"\n"+nonce)),
// the password itself never travels. The answer is sealed with AES-GCM under
// HMAC-SHA256(password, "WDTT-TURN-v1\n"+nonce): {"n": nonce12, "c": ciphertext}, both base64;
// the plaintext is {"u","p","urls","ttl"}.
//
// For a "vk" account (cookies of a signed-in login.vk.ru, link = the VK call's join id):
// login.vk.ru/?act=web_token → messages.getCallToken → the same Calls API steps with VK's app key.
// For an "ok" account: ok.ru/web-api/v2/videochat/getCallToken (the account's cookies) →
// calls.okcdn.ru auth.anonymLogin (despite the name: under that account) → vchat.joinConversationByLink.
// One set of credentials per account is reused for turnCredsReuse, so N clients cost one join.

import (
	"bytes"
	"crypto/aes"
	"crypto/cipher"
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"fmt"
	"io"
	"log"
	"net/http"
	neturl "net/url"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"
)

const (
	turnAccountsFileName = "turn_accounts.json"
	turnCredsReuse       = 5 * time.Minute
	turnAccountCooldown  = 10 * time.Minute
	turnRequestsPerMin   = 20
	okCallsAppKey        = "CPCCMQKGDIHBABABA" // the ok.ru web call page's own Calls API key
	turnUserAgent        = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/146.0.0.0 Safari/537.36"
)

type turnAccount struct {
	Name     string `json:"name"`
	Provider string `json:"provider"`
	Cookies  string `json:"cookies"`
	Link     string `json:"link"`
	Disabled bool   `json:"disabled"`
}

type turnAccountsFile struct {
	Accounts []turnAccount `json:"accounts"`
	Links    []string      `json:"links"`
}

type turnCreds struct {
	User string   `json:"u"`
	Pass string   `json:"p"`
	URLs []string `json:"urls"`
	TTL  int      `json:"ttl"`
}

type turnAccountState struct {
	creds     *turnCreds
	credsAt   time.Time
	coolUntil time.Time
	lastErr   string
}

var turnIssuer = struct {
	sync.Mutex
	dir      string
	modTime  time.Time
	file     turnAccountsFile
	state    map[string]*turnAccountState // by account name
	next     int
	requests map[string][]time.Time // by password key id: request times in the last minute
}{state: map[string]*turnAccountState{}, requests: map[string][]time.Time{}}

func initTurnIssuer(configDir string) { turnIssuer.dir = configDir }

// reloadTurnAccountsLocked re-reads turn_accounts.json when it changed (caller holds the lock).
func reloadTurnAccountsLocked() {
	path := filepath.Join(turnIssuer.dir, turnAccountsFileName)
	st, err := os.Stat(path)
	if err != nil {
		turnIssuer.file = turnAccountsFile{}
		turnIssuer.modTime = time.Time{}
		return
	}
	if st.ModTime().Equal(turnIssuer.modTime) {
		return
	}
	raw, err := os.ReadFile(path)
	if err != nil {
		log.Printf("[TURN] %s: %v", turnAccountsFileName, err)
		return
	}
	var f turnAccountsFile
	if err := json.Unmarshal(raw, &f); err != nil {
		log.Printf("[TURN] %s: bad json: %v", turnAccountsFileName, err)
		return
	}
	turnIssuer.file = f
	turnIssuer.modTime = st.ModTime()
	// An account whose cookies changed starts clean.
	turnIssuer.state = map[string]*turnAccountState{}
	log.Printf("[TURN] loaded %d account(s), %d call link(s)", len(f.Accounts), len(f.Links))
}

func handleAPITurnCreds(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		http.Error(w, `{"error":"Method not allowed"}`, http.StatusMethodNotAllowed)
		return
	}
	nonce := r.FormValue("nonce")
	password, _, valid := authenticateProfileRequest(r, "turn")
	if !valid {
		http.Error(w, `{"error":"Unauthorized"}`, http.StatusUnauthorized)
		return
	}
	if !turnRateAllow(profileKeyID(password)) {
		http.Error(w, `{"error":"Too many requests"}`, http.StatusTooManyRequests)
		return
	}
	creds, err := issueTurnCreds()
	if err != nil {
		log.Printf("[TURN] no credentials: %v", err)
		http.Error(w, `{"error":"Unavailable"}`, http.StatusServiceUnavailable)
		return
	}
	plain, _ := json.Marshal(creds)
	sealed, err := sealTurnCreds(password, nonce, plain)
	if err != nil {
		http.Error(w, `{"error":"Internal error"}`, http.StatusInternalServerError)
		return
	}
	w.Header().Set("Content-Type", "application/json")
	w.Header().Set("Cache-Control", "no-store")
	w.Write(sealed)
}

func turnRateAllow(key string) bool {
	turnIssuer.Lock()
	defer turnIssuer.Unlock()
	now := time.Now()
	kept := turnIssuer.requests[key][:0]
	for _, t := range turnIssuer.requests[key] {
		if now.Sub(t) < time.Minute {
			kept = append(kept, t)
		}
	}
	if len(kept) >= turnRequestsPerMin {
		turnIssuer.requests[key] = kept
		return false
	}
	turnIssuer.requests[key] = append(kept, now)
	if len(turnIssuer.requests) > 65536 { // keep the map bounded
		turnIssuer.requests = map[string][]time.Time{}
	}
	return true
}

func sealTurnCreds(password, nonce string, plain []byte) ([]byte, error) {
	mac := hmac.New(sha256.New, []byte(password))
	mac.Write([]byte("WDTT-TURN-v1\n" + nonce))
	block, err := aes.NewCipher(mac.Sum(nil))
	if err != nil {
		return nil, err
	}
	gcm, err := cipher.NewGCM(block)
	if err != nil {
		return nil, err
	}
	n := make([]byte, gcm.NonceSize())
	if _, err := rand.Read(n); err != nil {
		return nil, err
	}
	return json.Marshal(map[string]string{
		"n": base64.StdEncoding.EncodeToString(n),
		"c": base64.StdEncoding.EncodeToString(gcm.Seal(nil, n, plain, nil)),
	})
}

// issueTurnCreds returns the reused credentials of the next healthy account, joining the call afresh
// when they are older than turnCredsReuse; an account that fails rests for turnAccountCooldown.
func issueTurnCreds() (*turnCreds, error) {
	turnIssuer.Lock()
	reloadTurnAccountsLocked()
	accounts := turnIssuer.file.Accounts
	links := turnIssuer.file.Links
	if len(accounts) == 0 {
		turnIssuer.Unlock()
		return nil, fmt.Errorf("no accounts configured")
	}
	now := time.Now()
	start := turnIssuer.next % len(accounts)
	turnIssuer.next++
	type pick struct {
		acc turnAccount
		st  *turnAccountState
	}
	var order []pick
	for i := 0; i < len(accounts); i++ {
		a := accounts[(start+i)%len(accounts)]
		if a.Disabled || a.Cookies == "" {
			continue
		}
		st := turnIssuer.state[a.Name]
		if st == nil {
			st = &turnAccountState{}
			turnIssuer.state[a.Name] = st
		}
		if now.Before(st.coolUntil) {
			continue
		}
		// Strictly round the accounts: the next one in turn answers, from its reused creds if fresh.
		if len(order) == 0 && st.creds != nil && now.Sub(st.credsAt) < turnCredsReuse {
			c := *st.creds
			turnIssuer.Unlock()
			return &c, nil
		}
		order = append(order, pick{a, st})
	}
	turnIssuer.Unlock()

	var errs []string
	for _, p := range order {
		link := p.acc.Link
		if link == "" && len(links) > 0 {
			link = links[int(now.Unix())%len(links)]
		}
		if link == "" {
			errs = append(errs, p.acc.Name+": no call link")
			continue
		}
		c, err := joinCallAs(p.acc, link)
		turnIssuer.Lock()
		if err != nil {
			p.st.coolUntil = time.Now().Add(turnAccountCooldown)
			p.st.lastErr = err.Error()
			turnIssuer.Unlock()
			log.Printf("[TURN] account %s failed, resting %v: %v", p.acc.Name, turnAccountCooldown, err)
			errs = append(errs, p.acc.Name+": "+err.Error())
			continue
		}
		p.st.creds, p.st.credsAt, p.st.lastErr = c, time.Now(), ""
		turnIssuer.Unlock()
		log.Printf("[TURN] account %s joined the call (urls=%d)", p.acc.Name, len(c.URLs))
		cc := *c
		return &cc, nil
	}
	if len(errs) == 0 {
		return nil, fmt.Errorf("every account is resting or disabled")
	}
	return nil, fmt.Errorf("%s", strings.Join(errs, "; "))
}

func joinCallAs(a turnAccount, link string) (*turnCreds, error) {
	switch a.Provider {
	case "", "ok":
		return joinOKCall(a.Cookies, link)
	case "vk":
		return joinVKCall(a.Cookies, link)
	default:
		return nil, fmt.Errorf("provider %q is not supported", a.Provider)
	}
}

var turnHTTP = &http.Client{Timeout: 20 * time.Second}

func turnPost(url, contentType, body string, hdr map[string]string) (map[string]interface{}, error) {
	req, err := http.NewRequest("POST", url, bytes.NewBufferString(body))
	if err != nil {
		return nil, err
	}
	req.Header.Set("User-Agent", turnUserAgent)
	req.Header.Set("Content-Type", contentType)
	for k, v := range hdr {
		req.Header.Set(k, v)
	}
	resp, err := turnHTTP.Do(req)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	b, err := io.ReadAll(io.LimitReader(resp.Body, 1<<20))
	if err != nil {
		return nil, err
	}
	var m map[string]interface{}
	if err := json.Unmarshal(b, &m); err != nil {
		return nil, fmt.Errorf("http %d: not json", resp.StatusCode)
	}
	return m, nil
}

// callJoinID turns a call link (vk.ru/call/join/…, ok.ru/joincall/…, or a bare id) into its join id.
func callJoinID(link string) string {
	link = strings.TrimSpace(link)
	for _, m := range []string{"/joincall/", "/call/join/"} {
		if i := strings.LastIndex(link, m); i >= 0 {
			link = link[i+len(m):]
		}
	}
	if i := strings.IndexAny(link, "?#/"); i >= 0 {
		link = link[:i]
	}
	return link
}

const (
	vkWebClientID = "7879029" // m.vk.ru
	vkCallsAppKey = "CDLGIBMGDIHBABABA"
	vkAPIVersion  = "5.291"
)

func joinVKCall(cookies, link string) (*turnCreds, error) {
	link = callJoinID(link)
	r, err := turnPost("https://login.vk.ru/?act=web_token", "application/x-www-form-urlencoded",
		"version=1&app_id="+vkWebClientID, map[string]string{
			"Cookie": cookies, "Origin": "https://m.vk.ru", "Referer": "https://m.vk.ru/", "Accept-Language": "ru-RU,ru;q=0.9",
		})
	if err != nil {
		return nil, fmt.Errorf("web_token: %w", err)
	}
	d, _ := r["data"].(map[string]interface{})
	access, _ := d["access_token"].(string)
	if access == "" {
		return nil, fmt.Errorf("web_token: no access_token (signed out?)")
	}
	r, err = turnPost("https://api.vk.ru/method/messages.getCallToken?v="+vkAPIVersion+"&client_id="+vkWebClientID,
		"application/x-www-form-urlencoded", "env=production&access_token="+neturl.QueryEscape(access),
		map[string]string{"Origin": "https://m.vk.ru", "Referer": "https://m.vk.ru/"})
	if err != nil {
		return nil, fmt.Errorf("getCallToken: %w", err)
	}
	if e, ok := r["error"].(map[string]interface{}); ok {
		return nil, fmt.Errorf("getCallToken: %v", e["error_msg"])
	}
	res, _ := r["response"].(map[string]interface{})
	token, _ := res["token"].(string)
	if token == "" {
		return nil, fmt.Errorf("getCallToken: no token")
	}
	api, _ := res["api_base_url"].(string)
	return joinCallsAPI(api, vkCallsAppKey, token, link)
}

func joinOKCall(cookies, link string) (*turnCreds, error) {
	link = callJoinID(link)
	r, err := turnPost("https://ok.ru/web-api/v2/videochat/getCallToken", "application/json", "{}", map[string]string{
		"Cookie": cookies, "Origin": "https://ok.ru", "Referer": "https://ok.ru/", "Accept-Language": "ru-RU,ru;q=0.9",
	})
	if err != nil {
		return nil, fmt.Errorf("getCallToken: %w", err)
	}
	res, _ := r["result"].(map[string]interface{})
	token, _ := res["token"].(string)
	if token == "" {
		return nil, fmt.Errorf("getCallToken: no token (signed out?)")
	}
	api, _ := res["apiUrl"].(string)
	return joinCallsAPI(api, okCallsAppKey, token, link)
}

// joinCallsAPI: the Calls API steps shared by OK and VK — auth.anonymLogin with the account's call
// token, then vchat.joinConversationByLink, whose turn_server is what the clients get.
func joinCallsAPI(api, appKey, token, link string) (*turnCreds, error) {
	api = strings.TrimRight(api, "/")
	if !strings.HasPrefix(api, "https://") {
		api = "https://calls.okcdn.ru"
	}
	fbDo := api + "/fb.do"
	dev := make([]byte, 16)
	rand.Read(dev)
	sd, _ := json.Marshal(map[string]interface{}{
		"version": 3, "device_id": fmt.Sprintf("%x-%x-%x-%x-%x", dev[0:4], dev[4:6], dev[6:8], dev[8:10], dev[10:16]),
		"client_version": 1.1, "client_type": "SDK_JS", "auth_token": token,
	})
	form := "application/x-www-form-urlencoded"
	r, err := turnPost(fbDo, form, "session_data="+neturl.QueryEscape(string(sd))+
		"&method=auth.anonymLogin&format=JSON&application_key="+appKey, nil)
	if err != nil {
		return nil, fmt.Errorf("anonymLogin: %w", err)
	}
	sessionKey, _ := r["session_key"].(string)
	if sessionKey == "" {
		return nil, fmt.Errorf("anonymLogin: %v", r["error_msg"])
	}
	r, err = turnPost(fbDo, form, "joinLink="+neturl.QueryEscape(link)+"&isVideo=false&protocolVersion=5&capabilities=6D7F"+
		"&method=vchat.joinConversationByLink&format=JSON&application_key="+appKey+
		"&session_key="+neturl.QueryEscape(sessionKey), nil)
	if err != nil {
		return nil, fmt.Errorf("joinConversationByLink: %w", err)
	}
	ts, _ := r["turn_server"].(map[string]interface{})
	c := &turnCreds{TTL: int(turnCredsReuse / time.Second)}
	c.User, _ = ts["username"].(string)
	c.Pass, _ = ts["credential"].(string)
	if raw, ok := ts["urls"].([]interface{}); ok {
		for _, u := range raw {
			if s, ok := u.(string); ok {
				c.URLs = append(c.URLs, s)
			}
		}
	}
	if c.User == "" || c.Pass == "" || len(c.URLs) == 0 {
		return nil, fmt.Errorf("joinConversationByLink: no turn_server (%v)", r["error_msg"])
	}
	return c, nil
}
