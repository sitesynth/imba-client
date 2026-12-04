// Package wdttmobile is the gomobile-bound surface for the qWDTT VK-TURN core, also linked into the
// desktop/iOS core (cores/coreapi). Options travel as ONE JSON string (see Options) so a new core
// setting never changes the bound signatures on any platform. The package name is distinct from
// olcrtc's `mobile` so the generated Java classes don't collide (this becomes Wdttmobile).
package wdttmobile

import (
	"context"
	"encoding/json"
	"strings"
	"sync"

	core "wg-turn-client"
)

// ConfigSink receives the WireGuard config the wdtt-server hands back (GETCONF), with an MTU line
// guaranteed. The host parses it and brings up the WireGuard tunnel.
type ConfigSink interface {
	OnConfig(wgConf string)
}

// VKAuthHandler is called when the core needs a VK account login for TURN credentials.
// The host opens a VK WebView, the user logs in, and the host feeds the TURN credentials back
// via PushTurnCreds. link is the VK call hash the core is trying to join.
type VKAuthHandler interface {
	OnVKAuthRequired(link string)
}

// Options mirrors core.Config; the JSON names are what the Kotlin side writes (the shared ones are the
// same as for the former WDTT Plus core, so stored locations keep working).
type Options struct {
	Peer        string `json:"peer"`
	VKHashes    string `json:"vk_hashes"`
	Password    string `json:"password"`
	Listen      string `json:"listen"`
	NumWorkers  int    `json:"workers"`
	DeviceID    string `json:"device_id"`
	CaptchaMode string `json:"captcha_mode"`
	TurnHost    string `json:"turn_host"`
	TurnPort    string `json:"turn_port"`
	// TurnTCP dials the TURN relay over TCP (networks that throttle UDP to VK, e.g. Rostelecom).
	TurnTCP bool `json:"turn_tcp"`
	// Obfs is the RTP camouflage: "audio" (default) or "video".
	Obfs string `json:"obfs"`
	// GoDNS is the DNS the core resolves VK with: yandex/cloudflare/google, doh-*, custom:IP, doh:URL.
	GoDNS string `json:"go_dns"`
	// VKAnonPath is the anonymous TURN credential path: "vkcalls" (default) or "legacy".
	VKAnonPath string `json:"vk_anon_path"`
	// VKAuth is the VK authentication mode: "anonymous" (default) or "account".
	// "account" requires a VKAuthHandler to be set via SetVKAuthHandler before Start.
	VKAuth string `json:"vk_auth"`
	// OKLinks lists the call links in VKHashes that are OK.ru calls, joined as a guest by the core
	// (АнтиБС); comma/space/newline separated.
	OKLinks string `json:"ok_links"`
	// OKPageURL / OKJoinURL override OK's guest-join requests ({link} = call id), from the remote config.
	OKPageURL string `json:"ok_page_url"`
	OKJoinURL string `json:"ok_join_url"`
	// VKFallback is the VK call used with the VK sign-in when the OK guest join fails.
	VKFallback string `json:"vk_fallback"`
	// TurnIssuer: our server issues OK TURN credentials first — "" off, "auto" (Peer host :56000) or a URL.
	TurnIssuer string `json:"turn_issuer"`
	// TurnIssuerDNS: the issuer's DNS zone for white-list networks ("{ip}" = peer IPv4, dashed).
	TurnIssuerDNS string `json:"turn_issuer_dns"`
	// Raw is qWDTT's Raw mode (no WireGuard): Peer is the server's raw port and Listen becomes a local
	// SOCKS5; the sink then gets "RAWCONF:…" instead of a WireGuard config.
	Raw bool `json:"raw"`
	// RawTun (with Raw): no SOCKS — the host builds its TUN from the "RAWCONF:…" the sink gets and hands
	// the fd over with AttachTunFd. Android only.
	RawTun bool `json:"raw_tun"`
}

func (o Options) vkAuthMode() string {
	m := strings.TrimSpace(o.VKAuth)
	if m == "account" {
		return "account"
	}
	return "anonymous"
}

func (o Options) config() core.Config {
	return core.Config{
		Peer:           o.Peer,
		VKHashes:       o.VKHashes,
		Password:       o.Password,
		Listen:         o.Listen,
		NumWorkers:     o.NumWorkers,
		DeviceID:       o.DeviceID,
		CaptchaMode:    o.CaptchaMode,
		TurnHost:       o.TurnHost,
		TurnPort:       o.TurnPort,
		TurnTCP:        o.TurnTCP,
		Obfs:           o.Obfs,
		GoDNS:          o.GoDNS,
		VKAnonPath:     o.VKAnonPath,
		RawMode:        o.Raw,
		RawTunFromHost: o.Raw && o.RawTun,
		VKAuthMode:     o.vkAuthMode(),
		OKLinks:        o.OKLinks,
		OKPageURL:      o.OKPageURL,
		OKJoinURL:      o.OKJoinURL,
		VKFallback:     o.VKFallback,
		TurnIssuer:     o.TurnIssuer,
		TurnIssuerDNS:  o.TurnIssuerDNS,
	}
}

var (
	mu      sync.Mutex
	cancel  context.CancelFunc
	lastErr string
)

// wdttVersion identifies the vendored core: qWDTT release + upstream commit.
const wdttVersion = "qWDTT 1.4.5 (7345d56)"

// Version returns the VK-TURN (qWDTT) core version for display in the app's settings.
func Version() string { return wdttVersion }

// Start launches the core in the background and returns immediately; any previous run is stopped
// first. optionsJSON is an Options object. An unparsable JSON is returned as an error; a failure inside
// the core later is reported by LastError. The WireGuard config arrives via sink.OnConfig once the
// first worker has fetched it.
func Start(optionsJSON string, sink ConfigSink) error {
	var opts Options
	if err := json.Unmarshal([]byte(optionsJSON), &opts); err != nil {
		return err
	}
	cfg := opts.config()
	if sink != nil {
		cfg.OnConfig = func(conf string) { sink.OnConfig(conf) }
	}

	mu.Lock()
	defer mu.Unlock()
	if cancel != nil {
		cancel()
	}
	lastErr = ""
	ctx, c := context.WithCancel(context.Background())
	cancel = c
	go func() {
		if err := core.Run(ctx, cfg); err != nil && ctx.Err() == nil {
			mu.Lock()
			lastErr = err.Error()
			mu.Unlock()
		}
	}()
	return nil
}

// AttachTunFd hands the host's TUN fd (a dup the core then owns and closes) to a Raw run started with
// raw_tun. Android only.
func AttachTunFd(fd int) { core.AttachTunFD(fd) }

// Stop cancels the running core. Idempotent.
func Stop() {
	mu.Lock()
	defer mu.Unlock()
	if cancel != nil {
		cancel()
		cancel = nil
	}
}

// IsRunning reports whether the core is currently active.
func IsRunning() bool { return core.IsRunning() }

// LastError is why the last Start's core stopped on its own ("" while fine / after a normal Stop).
func LastError() string {
	mu.Lock()
	defer mu.Unlock()
	return lastErr
}

// CheckHashes probes the VK call hashes (comma/space/newline separated) for TURN credentials and
// returns one "index|hash|status|message" line per hash, newline-joined. status: ok, captcha, dead,
// limited, network, error. Blocks up to ~90 s per hash.
func CheckHashes(vkHashes string) string {
	return strings.Join(core.CheckHashes(context.Background(), vkHashes), "\n")
}

// SetVKAuthHandler installs the VK account login bridge. When the core needs TURN credentials and
// VKAuth is "account", it calls handler.OnVKAuthRequired(link). The host opens a VK WebView, the
// user logs in and joins the call, and the host feeds the resulting TURN credentials back via
// PushTurnCreds. Pass nil to remove the handler.
func SetVKAuthHandler(handler VKAuthHandler) {
	if handler == nil {
		core.SetVKAuthRequestHook(nil)
		return
	}
	core.SetVKAuthRequestHook(func(link string) {
		handler.OnVKAuthRequired(link)
	})
}

// PushTurnCreds feeds TURN credentials obtained from a VK account login back into the core.
// payload is "link|base64json" where base64json decodes to {"u":"…","p":"…","urls":["turn:…"]}.
// Call with "link|error:…" to signal failure.
func PushTurnCreds(payload string) { core.PushTurnCreds(payload) }

// PushCaptcha feeds a captcha token solved outside the core into the VK auth flow.
func PushCaptcha(token string) { core.PushCaptchaResult(token) }

// SetPaused toggles the worker-group pause (e.g. on Android Doze).
func SetPaused(paused bool) { core.SetPaused(paused) }

// SetDeviceSleep is kept for the host's API; qWDTT pauses through SetPaused and has no separate
// screen-off hint.
func SetDeviceSleep(asleep bool) {}
