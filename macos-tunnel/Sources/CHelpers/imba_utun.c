#include "imba_utun.h"

#include <string.h>
#include <sys/ioctl.h>
#include <sys/socket.h>
#include <sys/kern_control.h>
#include <sys/sys_domain.h>

int imba_find_utun_fd(void) {
    struct ctl_info info;
    memset(&info, 0, sizeof(info));
    strncpy(info.ctl_name, "com.apple.net.utun_control", sizeof(info.ctl_name) - 1);

    for (int fd = 0; fd <= 1024; fd++) {
        struct sockaddr_ctl addr;
        socklen_t len = sizeof(addr);
        memset(&addr, 0, sizeof(addr));
        if (getpeername(fd, (struct sockaddr *)&addr, &len) != 0) continue;
        if (addr.sc_family != AF_SYSTEM) continue;
        if (info.ctl_id == 0 && ioctl(fd, CTLIOCGINFO, &info) != 0) continue;
        if (addr.sc_id == info.ctl_id) return fd;
    }
    return -1;
}
