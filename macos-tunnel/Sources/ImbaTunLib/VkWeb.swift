import AppKit
import Foundation
import WebKit

// АнтиБС on macOS: the VK window, the Mac counterpart of Android's VkCallAuthActivity. It is pure
// mechanics: the app passes the URL, the JS (interceptor, auto-join) and the texts from config.json,
// and polls the outcome. Cookies live in WebKit's default persistent store, so one VK sign-in
// (mode "login") is reused by every later call join (mode "call").
//
// Outcomes (imba_vkweb_poll): "creds:<json {username,credential,urls}>", "login_required",
// "login_done:<session cookie expiry, ms; 0 = unknown>", "closed".

private final class VkWeb: NSObject, WKNavigationDelegate, WKScriptMessageHandler, NSWindowDelegate {
    static let shared = VkWeb()

    private var window: NSWindow?
    private var web: WKWebView?
    private var status: NSTextField?
    private var opts: [String: Any] = [:]
    private var mode = "call"
    private var finished = false
    private var joinTimer: Timer?
    private var cookieTimer: Timer?
    private var joinTries = 0
    private let lock = NSLock()
    private var outcomes: [String] = []

    func push(_ s: String) { lock.lock(); outcomes.append(s); lock.unlock() }

    func poll() -> String? {
        lock.lock(); defer { lock.unlock() }
        return outcomes.isEmpty ? nil : outcomes.removeFirst()
    }

    private func str(_ k: String, _ def: String = "") -> String { (opts[k] as? String) ?? def }

    func open(_ o: [String: Any]) {
        close(silently: true)
        opts = o
        mode = str("mode", "call")
        finished = false
        joinTries = 0
        guard let url = URL(string: str("url")), url.scheme == "https" else { push("closed"); return }

        let cfg = WKWebViewConfiguration()
        cfg.websiteDataStore = .default()
        let ucc = WKUserContentController()
        ucc.add(self, name: "wdtt")
        // The same JS as Android: it calls window.WdttVkAuth.onTurnServer(json).
        let shim = "window.WdttVkAuth={onTurnServer:function(j){window.webkit.messageHandlers.wdtt.postMessage(String(j));}};"
        ucc.addUserScript(WKUserScript(source: shim, injectionTime: .atDocumentStart, forMainFrameOnly: false))
        // The call page keeps «Присоединиться» disabled until it gets a microphone/camera; give it
        // silent fake devices (no real capture, no permission prompt).
        if mode == "call", !str("media_js").isEmpty {
            ucc.addUserScript(WKUserScript(source: str("media_js"), injectionTime: .atDocumentStart, forMainFrameOnly: false))
        }
        if mode == "call", !str("intercept_js").isEmpty {
            ucc.addUserScript(WKUserScript(source: str("intercept_js"), injectionTime: .atDocumentStart, forMainFrameOnly: false))
        }
        cfg.userContentController = ucc

        let w = NSWindow(contentRect: NSRect(x: 0, y: 0, width: 440, height: 720),
                         styleMask: [.titled, .closable, .resizable], backing: .buffered, defer: false)
        w.title = str("title", "VK")
        w.isReleasedWhenClosed = false
        w.delegate = self
        let root = NSView(frame: w.contentView!.bounds)
        root.autoresizingMask = [.width, .height]
        let label = NSTextField(labelWithString: str("status_text"))
        label.frame = NSRect(x: 12, y: root.bounds.height - 26, width: root.bounds.width - 24, height: 18)
        label.autoresizingMask = [.width, .minYMargin]
        label.textColor = .secondaryLabelColor
        label.font = .systemFont(ofSize: 12)
        let wv = WKWebView(frame: NSRect(x: 0, y: 0, width: root.bounds.width, height: root.bounds.height - 32), configuration: cfg)
        wv.autoresizingMask = [.width, .height]
        wv.navigationDelegate = self
        if !str("user_agent").isEmpty { wv.customUserAgent = str("user_agent") }
        root.addSubview(label)
        root.addSubview(wv)
        w.contentView = root
        w.center()
        window = w; web = wv; status = label
        if mode == "login" {
            NSApp.activate(ignoringOtherApps: true)
            w.makeKeyAndOrderFront(nil)
            if let probe = opts["probe"] as? [String: Any] {
                watchTokenProbe(probe)
            } else {
                watchSessionCookie(cfg.websiteDataStore.httpCookieStore)
            }
        } else {
            // Joining the call is background work: the page must load and run, but nobody needs to see it.
            w.alphaValue = 0
            w.ignoresMouseEvents = true
            w.setFrameOrigin(NSPoint(x: -10000, y: -10000))
            w.orderBack(nil)
        }
        wv.load(URLRequest(url: url))

        let timeout = (opts["timeout_s"] as? Double) ?? 0
        if timeout > 0 {
            DispatchQueue.main.asyncAfter(deadline: .now() + timeout) { [weak self] in
                guard let self, !self.finished, self.window === w else { return }
                self.finish("closed")
            }
        }
    }

    // VK signs in without a page navigation (its pages change the address in place), so the sign-in
    // is detected by its session cookie appearing in the store.
    private func watchSessionCookie(_ store: WKHTTPCookieStore) {
        let names = Set((opts["session_cookies"] as? [String]) ?? ["remixsid", "remixnsid", "remixsid6"])
        cookieTimer?.invalidate()
        cookieTimer = Timer.scheduledTimer(withTimeInterval: 1.0, repeats: true) { [weak self] _ in
            guard let self, !self.finished, self.mode == "login" else { return }
            store.getAllCookies { cookies in
                let session = cookies.filter { c in
                    names.contains(c.name) && !c.value.isEmpty && c.value != "DELETED" &&
                        (c.domain.hasSuffix("vk.com") || c.domain.hasSuffix("vk.ru")) &&
                        (c.expiresDate.map { $0 > Date() } ?? true)
                }
                guard !session.isEmpty, !self.finished else { return }
                // The real lifetime of the VK sign-in: the latest expiry of its session cookies (0 = unknown).
                let until = session.compactMap { $0.expiresDate }.max().map { Int64($0.timeIntervalSince1970 * 1000) } ?? 0
                self.status?.stringValue = self.str("done_text")
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) { [weak self] in self?.finish("login_done:\(until)") }
                self.cookieTimer?.invalidate(); self.cookieTimer = nil
            }
        }
    }

    private func finish(_ outcome: String) {
        if finished { return }
        finished = true
        push(outcome)
        close(silently: true)
    }

    func close(silently: Bool) {
        joinTimer?.invalidate(); joinTimer = nil
        cookieTimer?.invalidate(); cookieTimer = nil
        web?.configuration.userContentController.removeScriptMessageHandler(forName: "wdtt")
        web?.navigationDelegate = nil
        web?.stopLoading()
        if let w = window { w.delegate = nil; w.orderOut(nil); w.close() }
        window = nil; web = nil; status = nil
        if !silently && !finished { finished = true; push("closed") }
    }

    private func isLoginPage(_ url: URL) -> Bool {
        let s = ((url.host ?? "") + url.path).lowercased()
        let markers = (opts["login_markers"] as? [String]) ?? ["id.vk.", "login.vk.", "/auth", "authorize", "/login"]
        return markers.contains { !$0.isEmpty && s.contains($0.lowercased()) }
    }

    // MARK: WKNavigationDelegate

    func webView(_ webView: WKWebView, didCommit navigation: WKNavigation!) {
        guard let url = webView.url, !finished else { return }
        if isLoginPage(url) {
            if mode == "call" { finish("login_required") }
        }
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        guard mode == "call", !finished else { return }
        let setup = str("join_js")
        if !setup.isEmpty { webView.evaluateJavaScript(setup, completionHandler: nil) }
        scheduleJoin()
    }

    private func scheduleJoin() {
        let tryJs = str("join_try_js")
        guard !tryJs.isEmpty else { return }
        joinTimer?.invalidate()
        joinTimer = Timer.scheduledTimer(withTimeInterval: joinTries < 3 ? 0.8 : 2.0, repeats: false) { [weak self] _ in
            guard let self, !self.finished, self.joinTries <= 30 else { return }
            self.joinTries += 1
            self.web?.evaluateJavaScript(tryJs) { r, _ in
                if let s = r as? String, s.hasPrefix("clicked") {
                    self.status?.stringValue = self.str("joining_text")
                }
                // Keep trying until the TURN data arrives: a click on a still-disabled button does nothing.
                self.scheduleJoin()
            }
        }
    }

    // MARK: WKScriptMessageHandler

    func userContentController(_ ucc: WKUserContentController, didReceive message: WKScriptMessage) {
        guard mode == "call", !finished, let json = message.body as? String else { return }
        status?.stringValue = str("done_text")
        finish("creds:" + json)
    }

    // MARK: NSWindowDelegate

    func windowWillClose(_ notification: Notification) {
        guard !finished else { return }
        finished = true
        push("closed")
        joinTimer?.invalidate(); joinTimer = nil
        cookieTimer?.invalidate(); cookieTimer = nil
        window = nil; web = nil; status = nil
    }

    // A token from the saved cookies, no window: the VK user access token (login.vk.ru/?act=web_token →
    // data.access_token) or the OK call token (ok.ru/web-api/v2/videochat/getCallToken → result.token).
    // [o]: {url, body, origin, content_type}. Outcomes: "token:<t>", "login_required", "error:<reason>".
    func webToken(_ o: [String: Any]) { fetchToken(o) { self.push($0) } }

    private func fetchToken(_ o: [String: Any], _ done: @escaping (String) -> Void) {
        let urlStr = (o["url"] as? String) ?? "https://login.vk.ru/?act=web_token"
        let body = (o["body"] as? String) ?? "version=1&app_id=7879029"
        let origin = (o["origin"] as? String) ?? "https://m.vk.ru"
        let contentType = (o["content_type"] as? String) ?? "application/x-www-form-urlencoded"
        guard let url = URL(string: urlStr), url.scheme == "https" else { done("error:bad url"); return }
        WKWebsiteDataStore.default().httpCookieStore.getAllCookies { cookies in
            let host = url.host?.lowercased() ?? ""
            let jar = cookies.filter { c in
                let d = c.domain.lowercased().trimmingCharacters(in: CharacterSet(charactersIn: "."))
                return (host == d || host.hasSuffix("." + d)) && (c.expiresDate.map { $0 > Date() } ?? true)
            }
            if jar.isEmpty { done("login_required"); return }
            var req = URLRequest(url: url, timeoutInterval: 20)
            req.httpMethod = "POST"
            req.httpBody = body.data(using: .utf8)
            req.setValue(contentType, forHTTPHeaderField: "Content-Type")
            req.setValue(origin, forHTTPHeaderField: "Origin")
            req.setValue(origin + "/", forHTTPHeaderField: "Referer")
            for (k, v) in HTTPCookie.requestHeaderFields(with: jar) { req.setValue(v, forHTTPHeaderField: k) }
            let cfg = URLSessionConfiguration.ephemeral
            cfg.httpShouldSetCookies = false
            URLSession(configuration: cfg).dataTask(with: req) { data, _, err in
                if let err { done("error:" + err.localizedDescription); return }
                let obj = data.flatMap { try? JSONSerialization.jsonObject(with: $0) as? [String: Any] }
                if let d = obj?["data"] as? [String: Any], let t = d["access_token"] as? String, !t.isEmpty {
                    done("token:" + t)
                } else if let r = obj?["result"] as? [String: Any], let t = r["token"] as? String, !t.isEmpty {
                    done("token:" + t)
                } else {
                    done("login_required")
                }
            }.resume()
        }
    }

    // Login windows whose site has no known session cookie (OK): signed in once a token is issued for
    // the window's cookies ([probe] = the webToken request), checked every 2 s.
    private func watchTokenProbe(_ probe: [String: Any]) {
        cookieTimer?.invalidate()
        cookieTimer = Timer.scheduledTimer(withTimeInterval: 2.0, repeats: true) { [weak self] _ in
            guard let self, !self.finished, self.mode == "login" else { return }
            self.fetchToken(probe) { outcome in
                guard outcome.hasPrefix("token:") else { return }
                DispatchQueue.main.async {
                    guard !self.finished else { return }
                    self.status?.stringValue = self.str("done_text")
                    self.cookieTimer?.invalidate(); self.cookieTimer = nil
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) { [weak self] in self?.finish("login_done:0") }
                }
            }
        }
    }

    // Sign out: drop the cookies of the given sites (default VK) from the persistent store.
    func clearCookies(_ sites: [String] = ["vk.com", "vk.ru"]) {
        let store = WKWebsiteDataStore.default()
        store.fetchDataRecords(ofTypes: WKWebsiteDataStore.allWebsiteDataTypes()) { records in
            let hit = records.filter { r in sites.contains { r.displayName.contains($0) } }
            store.removeData(ofTypes: WKWebsiteDataStore.allWebsiteDataTypes(), for: hit) {}
        }
    }
}
/// Opens the VK window. [json]: {mode: "call"|"login", url, title, status_text, joining_text, done_text,
/// intercept_js, join_js, join_try_js, user_agent, timeout_s, login_markers: [..]}. 0 = queued.
@_cdecl("imba_vkweb_open")
public func imba_vkweb_open(_ json: UnsafePointer<CChar>?) -> Int32 {
    guard let json, let data = String(cString: json).data(using: .utf8),
          let o = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return -1 }
    DispatchQueue.main.async { VkWeb.shared.open(o) }
    return 0
}

/// Next outcome of the VK window, or NULL. Free with imba_tun_free.
@_cdecl("imba_vkweb_poll")
public func imba_vkweb_poll() -> UnsafeMutablePointer<CChar>? {
    guard let s = VkWeb.shared.poll() else { return nil }
    return strdup(s)
}

@_cdecl("imba_vkweb_close")
public func imba_vkweb_close() { DispatchQueue.main.async { VkWeb.shared.close(silently: false) } }

@_cdecl("imba_vkweb_clear_cookies")
public func imba_vkweb_clear_cookies() { DispatchQueue.main.async { VkWeb.shared.clearCookies() } }

/// Drops the cookies of the comma-separated sites (e.g. "ok.ru") — sign-out of OK.
@_cdecl("imba_vkweb_clear_site_cookies")
public func imba_vkweb_clear_site_cookies(_ sites: UnsafePointer<CChar>?) {
    guard let sites else { return }
    let list = String(cString: sites).split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
    guard !list.isEmpty else { return }
    DispatchQueue.main.async { VkWeb.shared.clearCookies(list) }
}

/// Asks for the VK user access token from the saved VK cookies; the outcome arrives through
/// imba_vkweb_poll ("token:…", "login_required", "error:…"). [json]: {url, body, origin} (optional).
@_cdecl("imba_vkweb_token")
public func imba_vkweb_token(_ json: UnsafePointer<CChar>?) -> Int32 {
    let o = json.flatMap { String(cString: $0).data(using: .utf8) }
        .flatMap { try? JSONSerialization.jsonObject(with: $0) as? [String: Any] } ?? [:]
    DispatchQueue.main.async { VkWeb.shared.webToken(o) }
    return 0
}
