package wdtt

import "syscall"

// SocketControl, when set by the host, runs on every socket the core opens to a TURN relay. The
// desktop pins them to the physical network interface with it (it has no VpnService.protect()), so
// another VPN on the machine (Happ) or our own TUN cannot swallow the relay's UDP. nil = no pinning.
var SocketControl func(network, address string, c syscall.RawConn) error
