// Signs one of OUR OK/VK accounts in and stores its cookies for wdtt-server's turn_accounts.json.
//
//   swiftc -O -o turn-account-login wdtt-server/tools/turn-account-login.swift
//   ./turn-account-login ok ok1 <OK call id>     # or: vk vk1 <VK call join id>
//
// A window opens on the provider's sign-in page (a fresh, private cookie store); sign in, open the
// call link if the site asks to, then press «Сохранить». The account (name, provider, cookies, link)
// is written into ~/imba-turn-accounts/accounts.json (mode 0600), replacing an entry of that name.
// The cookies are never printed.
import AppKit
import WebKit

let args = CommandLine.arguments
guard args.count >= 3, ["ok", "vk"].contains(args[1]) else {
    FileHandle.standardError.write("usage: turn-account-login ok|vk <name> [call link]\n".data(using: .utf8)!)
    exit(2)
}
let provider = args[1], name = args[2], link = args.count > 3 ? args[3] : ""
let startURL = provider == "ok" ? "https://ok.ru/" : "https://m.vk.ru/login"
// The cookies the server sends: ok.ru's for getCallToken, login.vk.ru's for web_token.
let cookieHost = provider == "ok" ? "ok.ru" : "login.vk.ru"

final class App: NSObject, NSApplicationDelegate, NSWindowDelegate {
    var window: NSWindow!
    var web: WKWebView!

    func applicationDidFinishLaunching(_ n: Notification) {
        let cfg = WKWebViewConfiguration()
        cfg.websiteDataStore = .nonPersistent()
        web = WKWebView(frame: .zero, configuration: cfg)
        web.customUserAgent = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/146.0.0.0 Safari/537.36"
        let save = NSButton(title: "Сохранить", target: self, action: #selector(save))
        save.bezelStyle = .rounded
        let bar = NSStackView(views: [NSTextField(labelWithString: "Аккаунт \(name) (\(provider)): войди и нажми"), save])
        let root = NSStackView(views: [bar, web])
        root.orientation = .vertical
        root.edgeInsets = NSEdgeInsets(top: 8, left: 8, bottom: 0, right: 8)
        window = NSWindow(contentRect: NSRect(x: 0, y: 0, width: 520, height: 760),
                          styleMask: [.titled, .closable, .resizable], backing: .buffered, defer: false)
        window.title = "Серверный аккаунт \(name)"
        window.contentView = root
        window.delegate = self
        window.center()
        window.makeKeyAndOrderFront(nil)
        NSApp.activate(ignoringOtherApps: true)
        web.load(URLRequest(url: URL(string: startURL)!))
    }

    @objc func save() {
        web.configuration.websiteDataStore.httpCookieStore.getAllCookies { cookies in
            let jar = cookies.filter { c in
                let d = c.domain.lowercased().trimmingCharacters(in: CharacterSet(charactersIn: "."))
                return (cookieHost == d || cookieHost.hasSuffix("." + d)) && (c.expiresDate.map { $0 > Date() } ?? true)
            }
            guard !jar.isEmpty else { self.alert("Куки не найдены — войди в аккаунт и нажми ещё раз."); return }
            let header = jar.map { "\($0.name)=\($0.value)" }.joined(separator: "; ")
            do {
                try self.store(header)
                self.alert("Сохранено: \(name), кук \(jar.count).") { NSApp.terminate(nil) }
            } catch {
                self.alert("Не сохранилось: \(error.localizedDescription)")
            }
        }
    }

    func store(_ cookies: String) throws {
        let dir = FileManager.default.homeDirectoryForCurrentUser.appendingPathComponent("imba-turn-accounts")
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true, attributes: [.posixPermissions: 0o700])
        let file = dir.appendingPathComponent("accounts.json")
        var root: [String: Any] = ["accounts": [Any](), "links": [Any]()]
        if let d = try? Data(contentsOf: file), let o = try? JSONSerialization.jsonObject(with: d) as? [String: Any] { root = o }
        var accounts = (root["accounts"] as? [[String: Any]] ?? []).filter { ($0["name"] as? String) != name }
        var entry: [String: Any] = ["name": name, "provider": provider, "cookies": cookies]
        if !link.isEmpty { entry["link"] = link }
        accounts.append(entry)
        root["accounts"] = accounts
        let data = try JSONSerialization.data(withJSONObject: root, options: [.prettyPrinted, .sortedKeys])
        try data.write(to: file, options: .atomic)
        try FileManager.default.setAttributes([.posixPermissions: 0o600], ofItemAtPath: file.path)
    }

    func alert(_ text: String, then: (() -> Void)? = nil) {
        DispatchQueue.main.async {
            let a = NSAlert()
            a.messageText = text
            a.runModal()
            then?()
        }
    }

    func windowWillClose(_ n: Notification) { NSApp.terminate(nil) }
}

let app = NSApplication.shared
let delegate = App()
app.delegate = delegate
app.setActivationPolicy(.regular)
app.run()
