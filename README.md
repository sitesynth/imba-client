<p align="center">
  <a href="https://imba.run"><img src="assets/logo.png" alt="IMBA" width="300"></a>
</p>

<p align="center">
  <b>VPN-клиент для macOS, Windows и Android с обходом белых списков</b>
</p>

<p align="center">
  <a href="https://github.com/sitesynth/imba-client/releases/latest"><img src="https://img.shields.io/github/v/release/sitesynth/imba-client?label=%D0%B2%D0%B5%D1%80%D1%81%D0%B8%D1%8F&color=FFD731&labelColor=111111" alt="Версия"></a>
  <img src="https://img.shields.io/badge/macOS-12%2B-111111?logo=apple&logoColor=white" alt="macOS">
  <img src="https://img.shields.io/badge/Android-%D0%B4%D0%BE%D1%81%D1%82%D1%83%D0%BF%D0%BD%D0%BE-3DDC84?logo=android&logoColor=white" alt="Android">
  <img src="https://img.shields.io/badge/Windows-%D0%B4%D0%BE%D1%81%D1%82%D1%83%D0%BF%D0%BD%D0%BE-0078D6?logo=windows" alt="Windows">
  <img src="https://img.shields.io/badge/iOS-%D1%81%D0%BA%D0%BE%D1%80%D0%BE-lightgrey?logo=apple" alt="iOS">
</p>

<p align="center">
  <b>Русский</b> · <a href="README.en.md">English</a>
</p>

<p align="center">
  <img src="assets/mac.png" alt="IMBA для macOS" width="340">
</p>

## Возможности

- **АнтиБС** — режим обхода белых списков мобильных операторов. Три положения:
  - `OFF` — обычное подключение;
  - `AUTO` — обычное подключение, при блокировке автоматический переход на обходной канал;
  - `ON` — только обходной канал.
- **Системный VPN** — туннелируется весь трафик устройства, а не только браузер.
- **Вход по коду из письма** — подписка и серверы загружаются автоматически, без ссылок и ключей.
- **Выбор сервера** — список локаций с пингом в реальном времени.
- **Автоматическое резервирование канала** — у подключения есть запасной вход; если основной недоступен или заблокирован, приложение само переключается на резервный за секунды и возвращается обратно, когда основной снова работает. Ничего нажимать не нужно.
- **Переключение сетей** — соединение сохраняется при смене Wi-Fi ↔ мобильная сеть.
- **Аккаунт в приложении** — баланс, тариф, расход трафика, дата продления, пополнение.
- **Уведомления сервиса** — входящие сообщения внутри приложения.
- **Веб-прокси для Telegram** — бесплатно, без VPN и подписки; включается в [кабинете](https://imba.run/dashboard/vpn).

В разработке: iOS, eSIM, карта покрытия.

## Скачать

| Платформа | Файл |
|---|---|
| macOS, Apple Silicon (M1–M5) | [IMBA-macOS-AppleSilicon.dmg](https://github.com/sitesynth/imba-client/releases/latest/download/IMBA-macOS-AppleSilicon.dmg) |
| macOS, Intel | [IMBA-macOS-Intel.dmg](https://github.com/sitesynth/imba-client/releases/latest/download/IMBA-macOS-Intel.dmg) |
| Android | [IMBA-Android.apk](https://github.com/sitesynth/imba-client/releases/download/v4.0.0-android/IMBA-Android.apk) |
| Windows 10/11 — установщик | [IMBA-4.0.0-x64-installer.exe](https://github.com/sitesynth/imba-client/releases/download/v4.0.0-windows/IMBA-4.0.0-x64-installer.exe) |
| Windows 10/11 — portable | [IMBA-4.0.0-x64-portable.exe](https://github.com/sitesynth/imba-client/releases/download/v4.0.0-windows/IMBA-4.0.0-x64-portable.exe) |
| Windows на ARM — установщик | [IMBA-4.0.0-arm64-installer.exe](https://github.com/sitesynth/imba-client/releases/download/v4.0.0-windows/IMBA-4.0.0-arm64-installer.exe) |
| Windows на ARM — portable | [IMBA-4.0.0-arm64-portable.exe](https://github.com/sitesynth/imba-client/releases/download/v4.0.0-windows/IMBA-4.0.0-arm64-portable.exe) |
| iOS, Google Play | скоро |

Все версии: [Releases](https://github.com/sitesynth/imba-client/releases).

## Установка

### macOS

1. Скачайте `.dmg` под свой процессор ( → «Об этом Mac» → «Чип»).
2. Перетащите **IMBA** в «Программы».
3. Войдите по почте и нажмите кнопку подключения. При первом подключении macOS один раз запросит пароль администратора.

Приложение подписано и нотаризовано Apple. Системное расширение не требуется.

### Android

1. Скачайте `.apk` и откройте его.
2. Разрешите установку из этого источника, если система спросит.
3. Войдите по почте и подключитесь.

### Windows

**Portable** (`IMBA-*-portable.exe`) — запускается без установки.  
**Установщик** (`IMBA-*-installer.exe`) — устанавливает приложение с ярлыком и автозапуском.

1. Скачайте нужный `.exe` и запустите.
2. Если Windows покажет предупреждение: «Подробнее» → «Выполнить в любом случае».
3. Войдите по почте и подключитесь.

## FAQ

**Что такое белые списки?**
Режим, при котором мобильный оператор открывает доступ только к разрешённым сайтам. Обычные VPN-протоколы в нём не подключаются. Для таких сетей есть АнтиБС.

**Какой режим АнтиБС выбрать?**
`AUTO` подходит почти всегда: если обычное подключение работает, используется оно.

**Где купить подписку?**
На [imba.run](https://imba.run) или прямо в приложении.

## Ссылки

- Сайт: [imba.run](https://imba.run)
- Кабинет: [imba.run/dashboard](https://imba.run/dashboard/vpn)
