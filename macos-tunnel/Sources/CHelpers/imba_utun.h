#ifndef IMBA_UTUN_H
#define IMBA_UTUN_H

/// File descriptor of the utun device NetworkExtension created for this provider process, or -1.
/// Same lookup Tun2SocksKit does on iOS: scan our fds for the "com.apple.net.utun_control" peer.
int imba_find_utun_fd(void);

#endif
