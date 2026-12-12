<p align="center">
  <a href="https://imba.run"><img src="assets/logo.png" alt="IMBA" width="300"></a>
</p>

<p align="center">
  <b>VPN client for macOS and Android that bypasses mobile whitelists</b>
</p>

<p align="center">
  <a href="https://github.com/sitesynth/imba-client/releases/latest"><img src="https://img.shields.io/github/v/release/sitesynth/imba-client?label=release&color=FFD731&labelColor=111111" alt="Release"></a>
  <img src="https://img.shields.io/badge/macOS-12%2B-111111?logo=apple&logoColor=white" alt="macOS">
  <img src="https://img.shields.io/badge/Android-available-3DDC84?logo=android&logoColor=white" alt="Android">
  <img src="https://img.shields.io/badge/Windows-available-0078D6?logo=windows" alt="Windows">
  <img src="https://img.shields.io/badge/iOS-soon-lightgrey?logo=apple" alt="iOS">
</p>

<p align="center">
  <a href="README.md">Русский</a> · <b>English</b>
</p>

<p align="center">
  <img src="assets/mac.png" alt="IMBA for macOS" width="340">
</p>

## Features

- **AntiWL** — bypass mode for mobile carrier whitelists. Three positions:
  - `OFF` — regular connection;
  - `AUTO` — regular connection, falls back to the bypass channel automatically when blocked;
  - `ON` — bypass channel only.
- **System-wide VPN** — all device traffic is tunneled, not just the browser.
- **Email code sign-in** — subscription and servers load automatically, no links or keys.
- **Server selection** — locations with live ping.
- **Automatic channel failover** — the connection has a spare entry point; if the main one is unreachable or blocked, the app switches to the reserve within seconds and goes back once the main one works again. Nothing to tap.
- **Network handover** — the connection survives switching between Wi-Fi and mobile data.
- **In-app account** — balance, plan, traffic usage, renewal date, top-up.
- **Service notifications** — messages delivered inside the app.
- **Telegram web proxy** — free, no VPN or subscription needed; enable it in the [dashboard](https://imba.run/dashboard/vpn).

In progress: iOS, eSIM, coverage map.

## Download

| Platform | File |
|---|---|
| macOS, Apple Silicon (M1–M5) | [IMBA-macOS-AppleSilicon.dmg](https://github.com/sitesynth/imba-client/releases/latest/download/IMBA-macOS-AppleSilicon.dmg) |
| macOS, Intel | [IMBA-macOS-Intel.dmg](https://github.com/sitesynth/imba-client/releases/latest/download/IMBA-macOS-Intel.dmg) |
| Android | [IMBA-Android.apk](https://github.com/sitesynth/imba-client/releases/download/v4.0.0-android/IMBA-Android.apk) |
| Windows 10/11 | [IMBA-Windows-x64.exe](https://github.com/sitesynth/imba-client/releases/download/v4.0.0-windows/IMBA-Windows-x64.exe) |
| Windows on ARM | [IMBA-Windows-ARM64.exe](https://github.com/sitesynth/imba-client/releases/download/v4.0.0-windows/IMBA-Windows-ARM64.exe) |
| iOS, Google Play | soon |

All versions: [Releases](https://github.com/sitesynth/imba-client/releases).

## Installation

### macOS

1. Download the `.dmg` for your chip ( → About This Mac → Chip).
2. Drag **IMBA** to Applications.
3. Sign in with your email and press connect. On the first connection macOS asks for the administrator password once.

The app is signed and notarized by Apple. No system extension required.

### Android

1. Download the `.apk` and open it.
2. Allow installs from this source if prompted.
3. Sign in with your email and connect.

## FAQ

**What are whitelists?**
A mode where the mobile carrier only allows access to approved sites. Regular VPN protocols can't connect there. AntiWL is made for these networks.

**Which AntiWL mode should I use?**
`AUTO` fits almost always: if the regular connection works, it is used.

**Where do I get a subscription?**
At [imba.run](https://imba.run) or right in the app.

## Links

- Website: [imba.run](https://imba.run)
- Dashboard: [imba.run/dashboard](https://imba.run/dashboard/vpn)
