import AppKit
import Foundation
import WebKit

// A web radio over the app (the URL comes from the JSON): a WKWebView laid exactly over the app's window as its child
// window, with a «Назад» bar on top. «Назад» only hides it — the page keeps playing, and the app's small
// widget shows the track. The site reports the track through the "imbaRadio" message handler and takes
// commands through window.imbaRadio.{play,pause,next,prev}().

private final class Radio: NSObject, WKScriptMessageHandler, NSWindowDelegate {
    static let shared = Radio()

    private var window: NSWindow?
    private var web: WKWebView?
    private var url: URL?
    private let lock = NSLock()
    private var nowPlaying: String?   // JSON from the page: {title, artist, cover, playing}

    var state: String? { lock.lock(); defer { lock.unlock() }; return nowPlaying }

    func open(_ o: [String: Any]) {
        guard let u = URL(string: (o["url"] as? String) ?? ""), u.scheme == "https" else { return }
        let host = NSApp.mainWindow ?? NSApp.windows.first { $0.isVisible && $0 !== window && $0.parent == nil }
        if window == nil || url != u {
            close()
            build(u, back: (o["back_text"] as? String) ?? "← Назад")
        }
        guard let w = window else { return }
        if let host {
            w.setFrame(host.frame, display: false)
            if w.parent !== host { w.parent?.removeChildWindow(w); host.addChildWindow(w, ordered: .above) }
        }
        NSApp.activate(ignoringOtherApps: true)
        w.makeKeyAndOrderFront(nil)
    }

    private func build(_ u: URL, back: String) {
        let cfg = WKWebViewConfiguration()
        cfg.websiteDataStore = .default()
        cfg.mediaTypesRequiringUserActionForPlayback = []
        let ucc = WKUserContentController()
        ucc.add(self, name: "imbaRadio")
        cfg.userContentController = ucc

        let w = NSWindow(contentRect: NSRect(x: 0, y: 0, width: 440, height: 720),
                         styleMask: [.titled, .fullSizeContentView], backing: .buffered, defer: false)
        w.titleVisibility = .hidden
        w.titlebarAppearsTransparent = true
        w.isReleasedWhenClosed = false
        w.delegate = self
        // no window buttons: «Назад» sits at the very left edge
        for b in [NSWindow.ButtonType.closeButton, .miniaturizeButton, .zoomButton] { w.standardWindowButton(b)?.isHidden = true }
        let root = NSView(frame: w.contentView!.bounds)
        root.autoresizingMask = [.width, .height]
        let barH: CGFloat = 44
        let bar = NSView(frame: NSRect(x: 0, y: root.bounds.height - barH, width: root.bounds.width, height: barH))
        bar.autoresizingMask = [.width, .minYMargin]
        bar.wantsLayer = true
        bar.layer?.backgroundColor = NSColor.black.cgColor
        let button = NSButton(title: back, target: self, action: #selector(hide))
        button.isBordered = false
        button.attributedTitle = NSAttributedString(string: back, attributes: [
            .foregroundColor: NSColor.white, .font: NSFont.systemFont(ofSize: 14, weight: .bold)])
        button.frame = NSRect(x: 12, y: 8, width: 180, height: 28)
        button.alignment = .left
        bar.addSubview(button)
        let wv = WKWebView(frame: NSRect(x: 0, y: 0, width: root.bounds.width, height: root.bounds.height - barH), configuration: cfg)
        wv.autoresizingMask = [.width, .height]
        root.addSubview(wv)
        root.addSubview(bar)
        w.contentView = root
        window = w; web = wv; url = u
        wv.load(URLRequest(url: u))
    }

    @objc func hide() {
        guard let w = window else { return }
        w.parent?.removeChildWindow(w)
        w.orderOut(nil)
        w.parent?.makeKeyAndOrderFront(nil)
    }

    func control(_ cmd: String) {
        guard ["play", "pause", "next", "prev"].contains(cmd) else { return }
        web?.evaluateJavaScript("window.imbaRadio&&window.imbaRadio.\(cmd)()", completionHandler: nil)
    }

    func close() {
        if let w = window { w.parent?.removeChildWindow(w); w.orderOut(nil) }
        web?.configuration.userContentController.removeScriptMessageHandler(forName: "imbaRadio")
        web?.stopLoading()
        web?.loadHTMLString("", baseURL: nil)   // stops the sound
        window = nil; web = nil; url = nil
        lock.lock(); nowPlaying = nil; lock.unlock()
    }

    func userContentController(_ ucc: WKUserContentController, didReceive message: WKScriptMessage) {
        guard JSONSerialization.isValidJSONObject(message.body),
              let d = try? JSONSerialization.data(withJSONObject: message.body),
              let s = String(data: d, encoding: .utf8) else { return }
        lock.lock(); nowPlaying = s; lock.unlock()
    }
}

/// Shows the radio over the app window. [json]: {url, back_text}. A second call with the same url just shows it again.
@_cdecl("imba_radio_open")
public func imba_radio_open(_ json: UnsafePointer<CChar>?) {
    guard let json, let data = String(cString: json).data(using: .utf8),
          let o = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return }
    DispatchQueue.main.async { Radio.shared.open(o) }
}

/// What the radio plays (JSON {title, artist, cover, playing}) or NULL. Free with imba_tun_free.
@_cdecl("imba_radio_state")
public func imba_radio_state() -> UnsafeMutablePointer<CChar>? {
    guard let s = Radio.shared.state else { return nil }
    return strdup(s)
}

/// play | pause | next | prev
@_cdecl("imba_radio_control")
public func imba_radio_control(_ cmd: UnsafePointer<CChar>?) {
    guard let cmd else { return }
    let c = String(cString: cmd)
    DispatchQueue.main.async { Radio.shared.control(c) }
}

/// Stops the radio and drops its window.
@_cdecl("imba_radio_close")
public func imba_radio_close() { DispatchQueue.main.async { Radio.shared.close() } }
