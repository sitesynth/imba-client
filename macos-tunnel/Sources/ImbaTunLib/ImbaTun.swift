import Foundation
import NetworkExtension
import SystemExtensions

// libimbatun.dylib — loaded by the JVM host app through JNA. It lives inside IMBA.app (Contents/Frameworks),
// so the process that calls it is the signed app: only that process may submit the system-extension
// request and own the NETunnelProviderManager. Every function is a plain C function; the blocking ones
// (probe/start/stop) are meant for a worker thread, never the UI thread.
//
// Return-code conventions: 0 = success, non-zero = failure with the text in imba_tun_last_error().

private let extensionBundleId = "live.imba.mac.tunnel"

private final class Controller: NSObject, OSSystemExtensionRequestDelegate {
    static let shared = Controller()

    private let queue = DispatchQueue(label: "live.imba.mac.tun")
    private let lock = NSLock()
    private var _manager: NETunnelProviderManager?
    private var _error = ""
    /// 0 idle, 1 waiting for the user's approval in System Settings, 2 finishing (saving the VPN
    /// configuration), 3 done, -1 failed.
    private var _activation: Int32 = 0

    var manager: NETunnelProviderManager? {
        get { lock.lock(); defer { lock.unlock() }; return _manager }
        set { lock.lock(); _manager = newValue; lock.unlock() }
    }
    var lastError: String {
        get { lock.lock(); defer { lock.unlock() }; return _error }
        set { lock.lock(); _error = newValue; lock.unlock() }
    }
    var activation: Int32 {
        get { lock.lock(); defer { lock.unlock() }; return _activation }
        set { lock.lock(); _activation = newValue; lock.unlock() }
    }

    /// Running inside IMBA.app with the extension embedded (not `java -jar`, not an unbundled build).
    var available: Bool {
        let url = Bundle.main.bundleURL
            .appendingPathComponent("Contents/Library/SystemExtensions/\(extensionBundleId).systemextension")
        return FileManager.default.fileExists(atPath: url.path)
    }

    // MARK: system extension activation

    func activate() {
        activation = 1
        lastError = ""
        let request = OSSystemExtensionRequest.activationRequest(forExtensionWithIdentifier: extensionBundleId, queue: queue)
        request.delegate = self
        OSSystemExtensionManager.shared.submitRequest(request)
    }

    func deactivate() {
        activation = 0
        let request = OSSystemExtensionRequest.deactivationRequest(forExtensionWithIdentifier: extensionBundleId, queue: queue)
        request.delegate = self
        OSSystemExtensionManager.shared.submitRequest(request)
    }

    func request(_ request: OSSystemExtensionRequest, actionForReplacingExtension existing: OSSystemExtensionProperties,
                 withExtension ext: OSSystemExtensionProperties) -> OSSystemExtensionRequest.ReplacementAction {
        .replace
    }

    func requestNeedsUserApproval(_ request: OSSystemExtensionRequest) {
        activation = 1
    }

    func request(_ request: OSSystemExtensionRequest, didFinishWithResult result: OSSystemExtensionRequest.Result) {
        // A finished deactivation (uninstall) leaves activation at 0 and must not create a VPN config.
        guard activation == 1 || activation == 2 else { return }
        activation = 2
        // The extension is in place; now the VPN configuration (macOS asks the user to allow it).
        queue.async {
            let semaphore = DispatchSemaphore(value: 0)
            self.ensureManager { _ in semaphore.signal() }
            _ = semaphore.wait(timeout: .now() + 120)
            self.activation = self.manager == nil ? -1 : 3
        }
    }

    func request(_ request: OSSystemExtensionRequest, didFailWithError error: Error) {
        lastError = error.localizedDescription
        if activation != 0 { activation = -1 }
    }

    // MARK: VPN configuration

    /// Loads (or creates and saves) the manager for our extension. `completion(nil)` = ready.
    func ensureManager(create: Bool = true, completion: @escaping (String?) -> Void) {
        NETunnelProviderManager.loadAllFromPreferences { managers, error in
            if let error {
                self.lastError = error.localizedDescription
                completion(error.localizedDescription)
                return
            }
            let existing = managers?.first {
                ($0.protocolConfiguration as? NETunnelProviderProtocol)?.providerBundleIdentifier == extensionBundleId
            }
            if let existing {
                self.manager = existing
                completion(nil)
                return
            }
            guard create else { completion("not configured"); return }
            let manager = NETunnelProviderManager()
            let proto = NETunnelProviderProtocol()
            proto.providerBundleIdentifier = extensionBundleId
            proto.serverAddress = "IMBA"
            manager.protocolConfiguration = proto
            manager.localizedDescription = "IMBA"
            manager.isEnabled = true
            manager.saveToPreferences { error in
                if let error {
                    self.lastError = error.localizedDescription
                    completion(error.localizedDescription)
                    return
                }
                // Reload: a freshly saved manager must be loaded again before it can start a tunnel.
                manager.loadFromPreferences { error in
                    if let error {
                        self.lastError = error.localizedDescription
                        completion(error.localizedDescription)
                    } else {
                        self.manager = manager
                        completion(nil)
                    }
                }
            }
        }
    }

    func probe() -> Int32 {
        guard available else { return 0 }
        let semaphore = DispatchSemaphore(value: 0)
        ensureManager(create: false) { _ in semaphore.signal() }
        _ = semaphore.wait(timeout: .now() + 5)
        return manager == nil ? 1 : 2
    }

    func start(json: String) -> Int32 {
        guard available else { lastError = "Расширение не встроено в приложение"; return 1 }
        guard let data = json.data(using: .utf8),
              let params = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else {
            lastError = "Некорректные параметры туннеля"; return 1
        }
        let ready = DispatchSemaphore(value: 0)
        var failure: String?
        ensureManager(create: false) { failure = $0; ready.signal() }
        _ = ready.wait(timeout: .now() + 10)
        guard let manager, failure == nil else {
            lastError = "Системное расширение не установлено: \(failure ?? "нет конфигурации VPN")"; return 1
        }

        let proto = (manager.protocolConfiguration as? NETunnelProviderProtocol) ?? NETunnelProviderProtocol()
        proto.providerBundleIdentifier = extensionBundleId
        proto.serverAddress = "IMBA"
        proto.providerConfiguration = params
        manager.protocolConfiguration = proto
        manager.isEnabled = true

        let saved = DispatchSemaphore(value: 0)
        var saveError: String?
        manager.saveToPreferences { error in
            if let error { saveError = error.localizedDescription; saved.signal(); return }
            manager.loadFromPreferences { error in saveError = error?.localizedDescription; saved.signal() }
        }
        _ = saved.wait(timeout: .now() + 60)
        if let saveError { lastError = saveError; return 1 }

        do { try manager.connection.startVPNTunnel() } catch {
            lastError = error.localizedDescription; return 1
        }
        // startVPNTunnel returns at once; wait for the extension to say connected (or die).
        // The status right after startVPNTunnel() is still the old "disconnected": it only counts as a
        // failure once the system has moved past it (or a few seconds went by without any change).
        let begin = Date()
        var started = false
        let deadline = begin.addingTimeInterval(30)
        while Date() < deadline {
            switch manager.connection.status {
            case .connected: return 0
            case .disconnected, .invalid:
                if started || Date().timeIntervalSince(begin) > 5 {
                    lastError = lastDisconnectError(manager) ?? "Туннель остановился при запуске"
                    return 1
                }
                Thread.sleep(forTimeInterval: 0.2)
            default:
                started = true
                Thread.sleep(forTimeInterval: 0.2)
            }
        }
        lastError = "Туннель не поднялся за 30 секунд"
        manager.connection.stopVPNTunnel()
        return 1
    }

    func stop() {
        guard let manager else { return }
        manager.connection.stopVPNTunnel()
        let deadline = Date().addingTimeInterval(10)
        while Date() < deadline, manager.connection.status != .disconnected, manager.connection.status != .invalid {
            Thread.sleep(forTimeInterval: 0.1)
        }
    }

    private func lastDisconnectError(_ manager: NETunnelProviderManager) -> String? {
        guard #available(macOS 13.0, *) else { return nil }
        let semaphore = DispatchSemaphore(value: 0)
        var text: String?
        manager.connection.fetchLastDisconnectError { text = $0?.localizedDescription; semaphore.signal() }
        _ = semaphore.wait(timeout: .now() + 3)
        return text
    }

    /// Removes the VPN configuration and asks the system to remove the extension.
    func uninstall() {
        let semaphore = DispatchSemaphore(value: 0)
        ensureManager(create: false) { _ in semaphore.signal() }
        _ = semaphore.wait(timeout: .now() + 5)
        if let manager {
            manager.connection.stopVPNTunnel()
            let removed = DispatchSemaphore(value: 0)
            manager.removeFromPreferences { _ in removed.signal() }
            _ = removed.wait(timeout: .now() + 10)
            self.manager = nil
        }
        deactivate()
    }
}

// MARK: - C API

private func cString(_ text: String) -> UnsafeMutablePointer<CChar>? { strdup(text) }

/// 0 = unavailable here, 1 = extension not installed/approved yet, 2 = ready. Blocking (≤5 s).
@_cdecl("imba_tun_probe")
public func imba_tun_probe() -> Int32 { Controller.shared.probe() }

/// Submits the system-extension activation (non-blocking). Poll imba_tun_activation_state().
@_cdecl("imba_tun_activate")
public func imba_tun_activate() -> Int32 {
    guard Controller.shared.available else {
        Controller.shared.lastError = "Расширение не встроено в приложение"
        return 1
    }
    Controller.shared.activate()
    return 0
}

/// 0 idle, 1 waiting for approval in System Settings, 2 saving the VPN configuration, 3 done, -1 failed.
@_cdecl("imba_tun_activation_state")
public func imba_tun_activation_state() -> Int32 { Controller.shared.activation }

/// Starts the tunnel with the given JSON parameters (see PacketTunnelProvider.TunnelParams). Blocking (≤ ~100 s).
@_cdecl("imba_tun_start")
public func imba_tun_start(_ json: UnsafePointer<CChar>?) -> Int32 {
    Controller.shared.start(json: json.map { String(cString: $0) } ?? "")
}

/// Stops the tunnel. Blocking (≤10 s).
@_cdecl("imba_tun_stop")
public func imba_tun_stop() { Controller.shared.stop() }

/// NEVPNStatus raw value of our tunnel: 0 invalid, 1 disconnected, 2 connecting, 3 connected, 4 reasserting, 5 disconnecting.
@_cdecl("imba_tun_status")
public func imba_tun_status() -> Int32 {
    Int32(Controller.shared.manager?.connection.status.rawValue ?? 0)
}

/// Removes the VPN configuration and the system extension.
@_cdecl("imba_tun_uninstall")
public func imba_tun_uninstall() { Controller.shared.uninstall() }

/// Last error text (malloc'ed, release with imba_tun_free), NULL when none.
@_cdecl("imba_tun_last_error")
public func imba_tun_last_error() -> UnsafeMutablePointer<CChar>? {
    let text = Controller.shared.lastError
    return text.isEmpty ? nil : cString(text)
}

@_cdecl("imba_tun_free")
public func imba_tun_free(_ p: UnsafeMutablePointer<CChar>?) { free(p) }
