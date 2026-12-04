package wdtt

// АнтиБС, VK sign-in path: with a VK user access token (the host gets it from the VK cookies saved by
// Settings → АнтиБС, via login.vk.ru/?act=web_token) the call is joined by plain requests, the same
// ones vk.ru's call page makes for a signed-in user — no page, no buttons:
//   messages.getCallToken → OK auth.anonymLogin (session_data v3 with that token) → joinConversationByLink.

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"io"
	neturl "net/url"

	fhttp "github.com/bogdanfinn/fhttp"
	tlsclient "github.com/bogdanfinn/tls-client"
	"github.com/bogdanfinn/tls-client/profiles"
	"github.com/google/uuid"
)

const (
	vkUserClientID = "7879029" // m.vk.ru
	vkUserOKAppKey = "CDLGIBMGDIHBABABA"
	okUserAppKey   = "CPCCMQKGDIHBABABA" // the ok.ru web call page's own Calls API key
	vkUserAPIVer   = "5.291"
)

type callsPost func(url, body string) (map[string]interface{}, error)

func newCallsPost(ctx context.Context) (callsPost, error) {
	client, err := tlsclient.NewHttpClient(tlsclient.NewNoopLogger(),
		tlsclient.WithTimeoutSeconds(20),
		tlsclient.WithClientProfile(profiles.Chrome_146),
		tlsclient.WithCookieJar(tlsclient.NewCookieJar()),
	)
	if err != nil {
		return nil, fmt.Errorf("calls: tls client: %w", err)
	}
	post := func(url, body string) (map[string]interface{}, error) {
		req, err := fhttp.NewRequestWithContext(ctx, "POST", url, bytes.NewBufferString(body))
		if err != nil {
			return nil, err
		}
		req.Header.Set("User-Agent", okUserAgent)
		req.Header.Set("Content-Type", "application/x-www-form-urlencoded")
		req.Header.Set("Origin", "https://m.vk.ru")
		req.Header.Set("Referer", "https://m.vk.ru/")
		resp, err := client.Do(req)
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
			return nil, fmt.Errorf("http %d: bad json", resp.StatusCode)
		}
		return m, nil
	}
	return post, nil
}

func getVKUserTurnCreds(ctx context.Context, accessToken, link string) (string, string, []string, error) {
	post, err := newCallsPost(ctx)
	if err != nil {
		return "", "", nil, err
	}
	r, err := post("https://api.vk.ru/method/messages.getCallToken?v="+vkUserAPIVer+"&client_id="+vkUserClientID,
		"env=production&access_token="+neturl.QueryEscape(accessToken))
	if err != nil {
		return "", "", nil, fmt.Errorf("VK user: getCallToken: %w", err)
	}
	if e, ok := r["error"].(map[string]interface{}); ok {
		return "", "", nil, fmt.Errorf("VK user: getCallToken: %v (error_code=%v)", e["error_msg"], e["error_code"])
	}
	resp, _ := r["response"].(map[string]interface{})
	callToken, _ := resp["token"].(string)
	if callToken == "" {
		return "", "", nil, fmt.Errorf("VK user: getCallToken: no token")
	}
	api, _ := resp["api_base_url"].(string)
	if api == "" {
		api = "https://calls.okcdn.ru"
	}
	return joinWithCallToken(post, api, vkUserOKAppKey, callToken, link)
}

// getOKUserTurnCreds joins the OK call with the call token of the user's OK sign-in (ok.ru's
// videochat/getCallToken, fetched by the host from its saved OK cookies).
func getOKUserTurnCreds(ctx context.Context, callToken, call string) (string, string, []string, error) {
	post, err := newCallsPost(ctx)
	if err != nil {
		return "", "", nil, err
	}
	return joinWithCallToken(post, "", okUserAppKey, callToken, call)
}

// joinWithCallToken: auth.anonymLogin with the account's call token, then joinConversationByLink.
func joinWithCallToken(post callsPost, api, appKey, callToken, link string) (string, string, []string, error) {
	if api == "" {
		api = "https://calls.okcdn.ru"
	}
	fbDo := api + "/fb.do"

	sd, _ := json.Marshal(map[string]interface{}{
		"version": 3, "device_id": uuid.New().String(), "client_version": 1.1, "client_type": "SDK_JS", "auth_token": callToken,
	})
	r, err := post(fbDo, "session_data="+neturl.QueryEscape(string(sd))+"&method=auth.anonymLogin&format=JSON&application_key="+appKey)
	if err != nil {
		return "", "", nil, fmt.Errorf("calls: anonymLogin: %w", err)
	}
	sessionKey, _ := r["session_key"].(string)
	if sessionKey == "" {
		return "", "", nil, fmt.Errorf("calls: anonymLogin: %v", r["error_msg"])
	}

	r, err = post(fbDo, "joinLink="+neturl.QueryEscape(link)+"&isVideo=false&protocolVersion=5&capabilities=6D7F"+
		"&method=vchat.joinConversationByLink&format=JSON&application_key="+appKey+"&session_key="+neturl.QueryEscape(sessionKey))
	if err != nil {
		return "", "", nil, fmt.Errorf("calls: joinConversationByLink: %w", err)
	}
	ts, _ := r["turn_server"].(map[string]interface{})
	user, _ := ts["username"].(string)
	pass, _ := ts["credential"].(string)
	var urls []string
	if raw, ok := ts["urls"].([]interface{}); ok {
		for _, u := range raw {
			if s, ok := u.(string); ok {
				urls = append(urls, s)
			}
		}
	}
	if user == "" || pass == "" || len(urls) == 0 {
		return "", "", nil, fmt.Errorf("calls: joinConversationByLink: no turn_server (%v)", r["error_msg"])
	}
	return user, pass, urls, nil
}
