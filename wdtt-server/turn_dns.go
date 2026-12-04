package main

// The TURN issuer over DNS, for networks where only allow-listed sites open (Russian mobile "white
// lists"): DNS still resolves everything, so the client's ordinary resolver carries the request to this
// server as the authoritative name server of its zone (each server has its own, delegated to it:
// "85-31-148-149.t.imba.live" NS → this host), and the sealed credentials come back in a TXT record.
//
// Query: TXT <base32 payload, split into ≤63-char labels>.<zone>. Payload (41 bytes):
//
//	ver=1 | ts uint32 (unix s) | rnd 4 bytes | key id 16 bytes (= profileKeyID(password) prefix) |
//	proof 16 bytes = HMAC-SHA256(password, "turn-dns\n" + hex(ts|rnd))[:16]
//
// Base32 is matched case-insensitively (resolvers may randomise the case). The request is valid for
// ±2 min and only once. Answer: TXT "ok:" + base64(gcm nonce | sealed JSON) — the same sealing as
// /api/turn/creds with nonce string hex(ts|rnd) — split into 255-byte strings; or TXT "e:<reason>".

import (
	"crypto/hmac"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/base32"
	"encoding/base64"
	"encoding/binary"
	"encoding/hex"
	"encoding/json"
	"log"
	"net"
	"strings"
	"sync"
	"time"

	"golang.org/x/net/dns/dnsmessage"
)

var dnsB32 = base32.StdEncoding.WithPadding(base32.NoPadding)

// Resolvers repeat a query (retries, several nodes): a repeat gets the first answer, not a refusal.
type turnDNSEntry struct {
	at   time.Time
	done chan struct{}
	ans  string
}

var turnDNSSeen = struct {
	sync.Mutex
	m map[string]*turnDNSEntry
}{m: map[string]*turnDNSEntry{}}

func startTurnDNS(listen, zone string) {
	zone = strings.ToLower(strings.Trim(strings.TrimSpace(zone), "."))
	if listen == "" || zone == "" {
		return
	}
	pc, err := net.ListenPacket("udp", listen)
	if err != nil {
		log.Printf("[TURN-DNS] listen %s: %v", listen, err)
		return
	}
	log.Printf("[TURN-DNS] zone %s on %s (UDP)", zone, listen)
	go func() {
		buf := make([]byte, 1500)
		for {
			n, addr, err := pc.ReadFrom(buf)
			if err != nil {
				log.Printf("[TURN-DNS] read: %v", err)
				return
			}
			req := append([]byte(nil), buf[:n]...)
			go func() {
				if resp := answerTurnDNS(req, zone); resp != nil {
					pc.WriteTo(resp, addr)
				}
			}()
		}
	}()
}

func answerTurnDNS(req []byte, zone string) []byte {
	var p dnsmessage.Parser
	h, err := p.Start(req)
	if err != nil || h.Response {
		return nil
	}
	q, err := p.Question()
	if err != nil {
		return nil
	}
	name := strings.ToLower(strings.TrimSuffix(q.Name.String(), "."))
	rh := dnsmessage.Header{ID: h.ID, Response: true, Authoritative: true, RecursionDesired: h.RecursionDesired}
	inZone := name == zone || strings.HasSuffix(name, "."+zone)
	if !inZone {
		rh.RCode = dnsmessage.RCodeRefused
		return buildDNS(rh, q, nil)
	}
	if q.Type != dnsmessage.TypeTXT || name == zone {
		return buildDNS(rh, q, nil) // NOERROR, no data
	}
	labels := strings.TrimSuffix(name, "."+zone)
	return buildDNS(rh, q, splitTXT(turnDNSAnswer(strings.ReplaceAll(labels, ".", ""))))
}

func turnDNSAnswer(b32 string) string {
	raw, err := dnsB32.DecodeString(strings.ToUpper(b32))
	if err != nil || len(raw) != 41 || raw[0] != 1 {
		return "e:bad request"
	}
	ts := int64(binary.BigEndian.Uint32(raw[1:5]))
	if d := time.Now().Unix() - ts; d > 120 || d < -120 {
		return "e:clock"
	}
	tag := hex.EncodeToString(raw[1:9])
	id := tag + hex.EncodeToString(raw[9:41])
	turnDNSSeen.Lock()
	now := time.Now()
	for k, e := range turnDNSSeen.m {
		if now.Sub(e.at) > 5*time.Minute {
			delete(turnDNSSeen.m, k)
		}
	}
	if e, ok := turnDNSSeen.m[id]; ok {
		turnDNSSeen.Unlock()
		select {
		case <-e.done:
			return e.ans
		case <-time.After(4 * time.Second):
			return "e:busy"
		}
	}
	entry := &turnDNSEntry{at: now, done: make(chan struct{})}
	turnDNSSeen.m[id] = entry
	turnDNSSeen.Unlock()
	entry.ans = turnDNSIssue(raw, tag)
	close(entry.done)
	return entry.ans
}

func turnDNSIssue(raw []byte, tag string) string {
	keyPrefix := hex.EncodeToString(raw[9:25])
	proof := raw[25:41]
	password := ""
	dbMutex.Lock()
	for pw, entry := range db.Passwords {
		if subtle.ConstantTimeCompare([]byte(profileKeyID(pw)[:32]), []byte(keyPrefix)) != 1 || isPasswordExpired(entry) || entry.IsDeactivated {
			continue
		}
		mac := hmac.New(sha256.New, []byte(pw))
		mac.Write([]byte("turn-dns\n" + tag))
		if hmac.Equal(proof, mac.Sum(nil)[:16]) {
			password = pw
		}
		break
	}
	dbMutex.Unlock()
	if password == "" {
		return "e:unauthorized"
	}
	if !turnRateAllow(profileKeyID(password)) {
		return "e:rate"
	}
	creds, err := issueTurnCreds()
	if err != nil {
		log.Printf("[TURN-DNS] no credentials: %v", err)
		return "e:unavailable"
	}
	plain, _ := json.Marshal(creds)
	sealed, err := sealTurnCreds(password, tag, plain)
	if err != nil {
		return "e:internal"
	}
	var s struct{ N, C string }
	json.Unmarshal(sealed, &s)
	n, _ := base64.StdEncoding.DecodeString(s.N)
	c, _ := base64.StdEncoding.DecodeString(s.C)
	return "ok:" + base64.StdEncoding.EncodeToString(append(n, c...))
}

func splitTXT(s string) []string {
	var out []string
	for len(s) > 255 {
		out = append(out, s[:255])
		s = s[255:]
	}
	return append(out, s)
}

func buildDNS(h dnsmessage.Header, q dnsmessage.Question, txt []string) []byte {
	b := dnsmessage.NewBuilder(make([]byte, 0, 512), h)
	b.EnableCompression()
	if b.StartQuestions() != nil || b.Question(q) != nil {
		return nil
	}
	if len(txt) > 0 {
		if b.StartAnswers() != nil {
			return nil
		}
		rh := dnsmessage.ResourceHeader{Name: q.Name, Type: dnsmessage.TypeTXT, Class: dnsmessage.ClassINET, TTL: 0}
		if b.TXTResource(rh, dnsmessage.TXTResource{TXT: txt}) != nil {
			return nil
		}
	}
	out, err := b.Finish()
	if err != nil {
		return nil
	}
	return out
}
