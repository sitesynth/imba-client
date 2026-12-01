import Foundation
import NetworkExtension

/// What the host app (JVM) sends in `providerConfiguration` for one connect. The cores (sing-box / xray
/// / ...) stay in the host app, which already builds their config for the Windows/Linux tunnel; this
/// extension only owns the utun and moves its packets into the core's local SOCKS5 (hev-socks5-tunnel).
struct TunnelParams {
    var socksPort = 10808
    var socksUser = ""
    var socksPass = ""
    var mtu = 1500
    var udpOverTcp = false
    var ipv6 = true
    var bypassLan = true
    /// IPv4 addresses or CIDRs that must stay OUT of the tunnel (VPN servers, LAN ranges).
    var excludedRoutes: [String] = []

    init?(_ dict: [String: Any]?) {
        guard let d = dict, let port = d["socksPort"] as? Int, port > 0, port < 65536 else { return nil }
        socksPort = port
        socksUser = d["socksUser"] as? String ?? ""
        socksPass = d["socksPass"] as? String ?? ""
        mtu = d["mtu"] as? Int ?? 1500
        udpOverTcp = d["udpOverTcp"] as? Bool ?? false
        ipv6 = d["ipv6"] as? Bool ?? true
        bypassLan = d["bypassLan"] as? Bool ?? true
        excludedRoutes = d["excludedRoutes"] as? [String] ?? []
    }
}

@objc(PacketTunnelProvider)
final class PacketTunnelProvider: NEPacketTunnelProvider {
    // TEST-NET-2 (RFC 5737): never a real destination, outside the 100.64/10 mapped-DNS pool and the
    // private ranges «Обход LAN» excludes (same constants as the iOS tunnel).
    private static let tunIPv4 = "198.51.100.1"
    private static let tunIPv4Remote = "198.51.100.2"
    private static let tunIPv6 = "fdfe:dcba:9876::1"
    private static let mapDnsAddress = "1.1.1.1"

    private static let lanRoutes: [(String, String)] = [
        ("127.0.0.0", "255.0.0.0"),
        ("169.254.0.0", "255.255.0.0"),
        ("224.0.0.0", "240.0.0.0"),
        ("255.255.255.255", "255.255.255.255"),
    ]

    private var configPath: String?
    private var hevRunning = false
    private var watchdog: DispatchSourceTimer?

    override func startTunnel(options: [String: NSObject]?, completionHandler: @escaping (Error?) -> Void) {
        let proto = protocolConfiguration as? NETunnelProviderProtocol
        guard let params = TunnelParams(proto?.providerConfiguration) else {
            completionHandler(Self.error("Нет параметров туннеля от приложения"))
            return
        }
        NSLog("IMBA tunnel: starting (socks 127.0.0.1:\(params.socksPort), \(params.excludedRoutes.count) excluded routes)")

        let settings = Self.networkSettings(params)
        setTunnelNetworkSettings(settings) { [weak self] error in
            guard let self else { return }
            if let error {
                completionHandler(Self.error("Не удалось применить настройки туннеля: \(error.localizedDescription)"))
                return
            }
            let fd = imba_find_utun_fd()
            guard fd >= 0 else {
                completionHandler(Self.error("Не найден utun-интерфейс"))
                return
            }
            do {
                self.configPath = try Self.writeHevConfig(params)
            } catch {
                completionHandler(Self.error("Не удалось записать конфиг hev: \(error.localizedDescription)"))
                return
            }
            self.hevRunning = true
            let path = self.configPath!
            Thread.detachNewThread { [weak self] in
                // Blocks until hev_socks5_tunnel_quit() or an error.
                let code = hev_socks5_tunnel_main_from_file(path, fd)
                NSLog("IMBA tunnel: hev-socks5-tunnel exited with \(code)")
                guard let self else { return }
                self.hevRunning = false
                // Exited on its own (not via stopTunnel): the utun would swallow all traffic — close it.
                if self.configPath != nil {
                    self.cancelTunnelWithError(Self.error("Туннель hev завершился (код \(code))"))
                }
            }
            self.startWatchdog(port: params.socksPort)
            completionHandler(nil)
        }
    }

    /// The cores live in the host app. If the app dies (crash, kill -9) the SOCKS port closes and this
    /// tunnel would blackhole the whole machine: drop it after ~20 s without the port.
    private func startWatchdog(port: Int) {
        var misses = 0
        let timer = DispatchSource.makeTimerSource(queue: DispatchQueue.global())
        timer.schedule(deadline: .now() + 10, repeating: 5)
        timer.setEventHandler { [weak self] in
            misses = Self.portOpen(port) ? 0 : misses + 1
            if misses >= 4 {
                NSLog("IMBA tunnel: the host app's SOCKS port is gone — closing the tunnel")
                self?.cancelTunnelWithError(Self.error("Приложение IMBA не отвечает"))
            }
        }
        timer.resume()
        watchdog = timer
    }

    private static func portOpen(_ port: Int) -> Bool {
        let fd = socket(AF_INET, SOCK_STREAM, 0)
        guard fd >= 0 else { return true }
        defer { close(fd) }
        var addr = sockaddr_in()
        addr.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
        addr.sin_family = sa_family_t(AF_INET)
        addr.sin_port = in_port_t(UInt16(port).bigEndian)
        addr.sin_addr.s_addr = inet_addr("127.0.0.1")
        let result = withUnsafePointer(to: &addr) {
            $0.withMemoryRebound(to: sockaddr.self, capacity: 1) { connect(fd, $0, socklen_t(MemoryLayout<sockaddr_in>.size)) }
        }
        return result == 0
    }

    override func stopTunnel(with reason: NEProviderStopReason, completionHandler: @escaping () -> Void) {
        NSLog("IMBA tunnel: stopping (reason \(reason.rawValue))")
        watchdog?.cancel()
        watchdog = nil
        // Cleared BEFORE quitting hev: its thread reads configPath == nil as "stopped on purpose".
        let path = configPath
        configPath = nil
        hev_socks5_tunnel_quit()
        if let path { try? FileManager.default.removeItem(atPath: path) }
        completionHandler()
    }

    /// "status" -> "up" while hev runs; lets the host tell a live tunnel from a dead one.
    override func handleAppMessage(_ messageData: Data, completionHandler: ((Data?) -> Void)?) {
        let message = String(data: messageData, encoding: .utf8) ?? ""
        let reply = message == "status" ? (hevRunning ? "up" : "down") : ""
        completionHandler?(reply.data(using: .utf8))
    }

    // MARK: - helpers

    private static func error(_ text: String) -> NSError {
        NSError(domain: "live.imba.mac.tunnel", code: 1, userInfo: [NSLocalizedDescriptionKey: text])
    }

    private static func networkSettings(_ p: TunnelParams) -> NEPacketTunnelNetworkSettings {
        let settings = NEPacketTunnelNetworkSettings(tunnelRemoteAddress: tunIPv4Remote)
        settings.mtu = NSNumber(value: p.mtu)

        let v4 = NEIPv4Settings(addresses: [tunIPv4], subnetMasks: ["255.255.255.0"])
        v4.includedRoutes = [NEIPv4Route.default()]
        var excluded: [NEIPv4Route] = []
        if p.bypassLan {
            excluded += lanRoutes.map { NEIPv4Route(destinationAddress: $0.0, subnetMask: $0.1) }
        }
        excluded += p.excludedRoutes.compactMap(route(from:))
        if !excluded.isEmpty { v4.excludedRoutes = excluded }
        settings.ipv4Settings = v4

        // Always capture IPv6 so raw IPv6 can't leak past the tunnel; hev blackholes it when IPv4 is forced.
        let v6 = NEIPv6Settings(addresses: [tunIPv6], networkPrefixLengths: [126])
        v6.includedRoutes = [NEIPv6Route.default()]
        settings.ipv6Settings = v6

        // hev answers DNS itself (mapdns) so names reach the core; "" = default resolver for every domain.
        let dns = NEDNSSettings(servers: [mapDnsAddress])
        dns.matchDomains = [""]
        settings.dnsSettings = dns
        return settings
    }

    /// "1.2.3.4" or "10.0.0.0/8" -> NEIPv4Route; anything else (IPv6, junk) is skipped.
    private static func route(from text: String) -> NEIPv4Route? {
        let parts = text.split(separator: "/", maxSplits: 1).map(String.init)
        guard let host = parts.first, isIPv4(host) else { return nil }
        let prefix = parts.count == 2 ? Int(parts[1]) ?? -1 : 32
        guard (0...32).contains(prefix) else { return nil }
        let mask: UInt32 = prefix == 0 ? 0 : UInt32.max << UInt32(32 - prefix)
        let maskText = [24, 16, 8, 0].map { String((mask >> UInt32($0)) & 0xff) }.joined(separator: ".")
        return NEIPv4Route(destinationAddress: host, subnetMask: maskText)
    }

    private static func isIPv4(_ text: String) -> Bool {
        var addr = in_addr()
        return inet_pton(AF_INET, text, &addr) == 1
    }

    private static func writeHevConfig(_ p: TunnelParams) throws -> String {
        var yaml = """
        tunnel:
          mtu: \(p.mtu)
          ipv4: \(tunIPv4)

        """
        if p.ipv6 { yaml += "  ipv6: '\(tunIPv6)'\n" }
        yaml += """

        socks5:
          address: 127.0.0.1
          port: \(p.socksPort)
          udp: '\(p.udpOverTcp ? "tcp" : "udp")'
          pipeline: false

        """
        if !p.socksUser.isEmpty {
            yaml += "  username: '\(p.socksUser)'\n  password: '\(p.socksPass)'\n"
        }
        yaml += """

        mapdns:
          address: \(mapDnsAddress)
          port: 53
          network: 100.64.0.0
          netmask: 255.192.0.0
          cache-size: 10000

        misc:
          task-stack-size: 24576
          tcp-buffer-size: 4096
          max-session-count: 1200
          connect-timeout: 10000
          tcp-read-write-timeout: 300000
          udp-read-write-timeout: 60000
          log-level: warn
        """
        // Credentials inside: a private directory, owner-only file, removed on stop.
        let dir = NSTemporaryDirectory() + "imba-tun"
        try FileManager.default.createDirectory(atPath: dir, withIntermediateDirectories: true,
                                                attributes: [.posixPermissions: 0o700])
        let path = dir + "/hev.yml"
        try yaml.write(toFile: path, atomically: true, encoding: .utf8)
        try FileManager.default.setAttributes([.posixPermissions: 0o600], ofItemAtPath: path)
        return path
    }
}
