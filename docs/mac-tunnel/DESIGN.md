# Системный туннель IMBA для macOS (этап 1: Developer ID, .dmg)

## Решение: ни (a), ни (b) — вариант (c)

| | (a) Kotlin/Native в расширении | (b) ядра Go в расширении, конфиг строит JVM | **(c) ядра остаются в приложении, расширение = только utun + hev** |
|---|---|---|---|
| Новый код | много (K/N macosArm64, appleMain) | gomobile `-target=macos`, Swift-мост на ~60 функций, все вспомогательные ядра (awg, vkturn, olcrtc, masterdns…) надо тоже переселять | ~250 строк Swift + 15 строк C |
| Движки | все, но через iOS-слой | только те, что успеем перенести | **все, как на Windows/Linux** |
| Маршрутизация РФ-напрямую | iOS-кодом | придётся переносить | **та же, что в прокси-режиме**: `RuRules`, профили, GeoIP — всё в ядре в приложении |
| Проверяемо без Xcode | нет | частично | да (swiftc, hev, codesign) |

Почему (c) работает: на Windows/Linux всё уже устроено так — ядра (`yptuncore`, JNA) живут в JVM, hev-socks5-tunnel
перекладывает пакеты из tun в SOCKS5 ядра. Не хватало только «привилегированного куска» для macOS: его заменяет
Network Extension. Петля «сокет ядра → снова в туннель» (то, что в брифе называлось причиной держать ядра в расширении)
закрыта тремя слоями, как на Windows/Linux:

1. sing-box: `auto_detect_interface` (в конфиге десктопа всегда `true`);
2. xray: `YpBindOutboundInterface` — на macOS теперь реально привязывает сокет к физическому интерфейсу через
   `IP_BOUND_IF` (`cores/cmd/yptuncore/bindiface_darwin.go`; раньше там была заглушка);
3. адреса серверов VPN и LAN вырезаны из маршрутов туннеля (`excludedRoutes` = `resolveBypassServerIps`, тот же список,
   что у Linux-туннеля).

Минус (c): трафик самой JVM (запросы к API, подписки) тоже идёт через туннель — как у любого VPN-клиента; а если
приложение упало, расширение осталось бы без ядра → у расширения есть сторож (порт SOCKS закрыт ~20 с → туннель гасится).

## Процессы

```
IMBA.app (live.imba.mac)                         root, система
 ├─ JVM (Compose UI, DesktopVpnManager)           live.imba.mac.tunnel.systemextension
 │   ├─ ядра sing-box/xray/awg/... (yptuncore)     ├─ NEPacketTunnelProvider
 │   │    SOCKS5 127.0.0.1:<порт> ◄───────────────┼── hev-socks5-tunnel ◄── utun (весь трафик Mac)
 │   └─ JNA ─► libimbatun.dylib ──NE API──────────►│   (+ mapdns 1.1.1.1 → имена доходят до ядра)
 └─ Contents/Library/SystemExtensions/…            └─ сторож порта SOCKS
```

## Передача данных приложение → расширение

`libimbatun.dylib` (Contents/Frameworks, грузится JNA, функции `imba_tun_*`) держит `NETunnelProviderManager` и кладёт
параметры в `providerConfiguration` (JSON → словарь): `socksPort, socksUser, socksPass, mtu, udpOverTcp, ipv6,
bypassLan, excludedRoutes[]`. Расширение читает их в `startTunnel`, ставит настройки сети (default route в utun,
excluded: LAN + серверы, DNS 1.1.1.1 с `matchDomains=[""]`), пишет hev-конфиг (0600, `NSTemporaryDirectory()/imba-tun`),
находит fd utun (C-функция `imba_find_utun_fd`, тот же способ, что у Tun2SocksKit) и запускает
`hev_socks5_tunnel_main_from_file`. Общих файлов и app group для обмена не нужно (группа в entitlements оставлена
только ради `NEMachServiceName`).

Гео-файлы расширению не нужны: маршрутизацию делает ядро в приложении. (Этот пункт брифа отпал.)

## Состояния и включение (по умолчанию выкл.)

* Старт приложения на macOS: режим «прокси», пока `MacTunnel.isReady()` ложно (нет dylib/расширения, не одобрено).
* Пользователь выбирает «ТУННЕЛЬ» → `DesktopSettingsController.selectConnectionMode` → `MacTunnel.install`:
  `OSSystemExtensionRequest.activationRequest` (macOS показывает «Расширение заблокировано» → Системные настройки →
  Конфиденциальность и безопасность → Разрешить), затем `saveToPreferences` (диалог «Добавить конфигурации VPN»).
  Режим переключается на туннель только после успеха; ошибки — в `yptun.log`.
* Последующие запуски: `probe()` находит конфигурацию → сразу туннель.
* `MacTunnel.uninstall()` (пока без кнопки в UI) снимает конфигурацию и расширение.

## Подпись, entitlements, Info.plist (всё в `macos-tunnel/Resources`)

* Приложение: bundle id `live.imba.mac` (скрипт переписывает `CFBundleIdentifier` у jpackage-приложения), профиль
  Developer ID → `Contents/embedded.provisionprofile`; entitlements: `application-identifier`, `team-identifier`,
  `com.apple.developer.system-extension.install`, `com.apple.developer.networking.networkextension =
  [packet-tunnel-provider-systemextension]`, app group `group.live.imba.mac`, + для JVM/JNA `allow-jit`,
  `allow-unsigned-executable-memory`, `disable-library-validation`.
* Расширение: `live.imba.mac.tunnel.systemextension` (`CFBundlePackageType=SYSX`), `NEProviderClasses
  {com.apple.networkextension.packet-tunnel: PacketTunnelProvider}`, `NEMachServiceName=group.live.imba.mac.tunnel`
  (обязан начинаться с app group), свой профиль, entitlements: networkextension (`…-systemextension`), app group.
* Подпись «изнутри наружу» с hardened runtime; вложенные Mach-O среды выполнения подписываются с `jvm.entitlements`
  (без ограниченных entitlements — иначе macOS убьёт процесс), ограниченные — только на `.app` и расширении.
* `macos-tunnel/build.sh`: `native` (hev из `YPtun/androidApp/src/main/jni/hev-socks5-tunnel`, расширение, dylib) →
  `assemble` → `sign` → `dmg` → `notarize` (notarytool + stapler). CI-черновик: `docs/ci/macos-tunnel.yml`.
* Архитектура — по раннеру (arm64 на macos-15, x64 на macos-15-intel), как у текущего dmg.

## Что проверено локально, что нет

Проверено: dylib и бинарник расширения компилируются и линкуются (arm64, Command Line Tools), hev собирается под macOS,
скрипт собирает/подписывает ad-hoc макет `.app` с расширением и делает .dmg, Go-файл `bindiface_darwin.go` собирается
под darwin, Kotlin (`:sharedUI:compileKotlinJvm :desktopApp:compileKotlin`) компилируется.
**Не проверено** (нужны сертификаты, профили и реальный Mac с одобрением): активация расширения, entitlements/профили,
notarization, реальный подъём туннеля, отсутствие петель, работа Claude Code CLI через туннель.

## Риски

1. **Профили/entitlements**: значения `packet-tunnel-provider-systemextension` и app group `group.live.imba.mac` должны быть
   в Developer ID-профилях обоих bundle id; на macOS группа с префиксом `group.` поддержана с macOS 15 — на старых
   системах может понадобиться группа вида `8XQ8MX34PH.live.imba.mac` (тогда поменять в `ext-Info.plist`/entitlements).
2. **JVM как «главный исполняемый файл»**: `OSSystemExtensionRequest` должен идти из процесса с подписанным
   `Bundle.main` (`IMBA.app`). jpackage-лаунчер подходит, но это не проверено; запуск через `java -jar` работать не будет.
3. **Приложение должно лежать в /Applications** (требование установки системных расширений).
4. **auto_detect_interface sing-box на macOS** при default route в utun — не проверено; запасные слои: excludedRoutes
   и привязка xray. Если петля всё же есть — симптом: туннель «подключён», трафика нет, в логе рост сокетов.
5. **Обновление расширения**: `CFBundleVersion` расширения (= номер сборки CI) должен расти, иначе macOS не заменит.
6. IPv6 захватывается и отбрасывается (ядра пинятся только по IPv4) — приложения уходят на IPv4.
7. Статистика скорости на macOS не подключена (`DesktopTrafficStats` возвращает null).
8. Этап 2 (Mac App Store): другой сертификат/профили, песочница, extension как app-extension (`.appex`), а не system
   extension; JVM-лаунчер в MAS-песочнице — отдельная большая задача. Здесь не затронут.
