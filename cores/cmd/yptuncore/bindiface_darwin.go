//go:build darwin

package main

import "syscall"

// <netinet/in.h>: IP_BOUND_IF — pin a socket to one interface, which beats the routing table. The
// macOS system tunnel (Network Extension) puts a default route on its utun, so every socket a core
// opens WITHOUT this goes back into the tunnel it is feeding.
const ipBoundIf = 25

func bindSocketToInterface(conn syscall.RawConn, index uint32) error {
	var sockErr error
	if err := conn.Control(func(fd uintptr) {
		sockErr = syscall.SetsockoptInt(int(fd), syscall.IPPROTO_IP, ipBoundIf, int(index))
	}); err != nil {
		return err
	}
	return sockErr
}
