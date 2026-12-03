package main

import (
	"net"
	"sync"
	"sync/atomic"
	"time"
)

// Downlink of the WireGuard path, spread over all of a device's workers.
//
// Each worker connection talks to the in-process WireGuard through its own
// loopback UDP socket, but a WireGuard peer has a single endpoint: the source
// address of the last packet it received. So WG always answers through the
// one connection that sent last, i.e. one TURN relay at a time, and the
// device's download speed was that of a single relay however many workers it
// had. Whichever connection's socket WG answers on now only hands the packet
// to this set, which deals it out over all the device's connections in chunks
// (downlinkChunkSizeFor / downlinkMaxDwellMS, the same as the raw path and the
// client's uplink), each written by its own downlinkWorker goroutine.
//
// Only to live connections: a worker whose relay died stays registered until
// its 30-minute read deadline, and every chunk dealt to it would be lost. The
// client sends a keepalive on every connection each 10 s, so a connection
// that has sent nothing for wgDownlinkStaleMS is skipped.
const wgDownlinkStaleMS = 15000

type wgDownlinkSet struct {
	mu       sync.Mutex
	sessions map[string]*rawClientSessions // keyed by device ID
}

var wgDownlink = &wgDownlinkSet{sessions: make(map[string]*rawClientSessions)}

func (s *wgDownlinkSet) register(deviceID string, conn net.Conn) *downlinkWorker {
	// Empty deviceID for the worker: WG traffic is accounted through IpcGet, not the raw counters.
	w := newDownlinkWorker(conn, "")
	atomic.StoreInt64(&w.lastRx, time.Now().UnixMilli())
	s.mu.Lock()
	cs := s.sessions[deviceID]
	if cs == nil {
		cs = &rawClientSessions{}
		s.sessions[deviceID] = cs
	}
	cs.workers = append(cs.workers, w)
	s.mu.Unlock()
	return w
}

func (s *wgDownlinkSet) unregister(deviceID string, w *downlinkWorker) {
	s.mu.Lock()
	if cs := s.sessions[deviceID]; cs != nil {
		for i, existing := range cs.workers {
			if existing == w {
				cs.workers = append(cs.workers[:i], cs.workers[i+1:]...)
				break
			}
		}
		if cs.rrIndex >= len(cs.workers) {
			cs.rrIndex = 0
		}
		cs.rrCount = 0
		if len(cs.workers) == 0 {
			delete(s.sessions, deviceID)
		}
	}
	s.mu.Unlock()
	// Removed from the set under the lock first, so send never enqueues into a stopped worker.
	w.stop()
}

// send queues pkt (a getBuf2048 buffer, owned by the set from here on) on the
// device's current chunk worker; if that worker's queue is full it starts a
// new chunk on the next live one that has room, and drops the packet if none has.
func (s *wgDownlinkSet) send(deviceID string, pkt []byte) {
	s.mu.Lock()
	defer s.mu.Unlock()
	cs := s.sessions[deviceID]
	if cs == nil || len(cs.workers) == 0 {
		putBuf2048(pkt)
		return
	}
	nw := len(cs.workers)
	if cs.rrIndex >= nw {
		cs.rrIndex = 0
	}
	now := time.Now().UnixMilli()
	if cs.chunkStartTs == 0 {
		cs.chunkStartTs = now
	} else if now-cs.chunkStartTs >= downlinkMaxDwellMS {
		cs.rrIndex = (cs.rrIndex + 1) % nw
		cs.rrCount = 0
		cs.chunkStartTs = now
	}
	for i := 0; i < nw; i++ {
		idx := (cs.rrIndex + i) % nw
		if now-atomic.LoadInt64(&cs.workers[idx].lastRx) > wgDownlinkStaleMS {
			continue
		}
		select {
		case cs.workers[idx].sendCh <- pkt:
			if i > 0 {
				cs.rrIndex, cs.rrCount, cs.chunkStartTs = idx, 0, now
			}
			cs.rrCount++
			if cs.rrCount >= downlinkChunkSizeFor(len(pkt)) {
				cs.rrIndex = (idx + 1) % nw
				cs.rrCount = 0
				cs.chunkStartTs = now
			}
			return
		default:
		}
	}
	cs.rrIndex = (cs.rrIndex + 1) % nw
	cs.rrCount = 0
	putBuf2048(pkt)
}
