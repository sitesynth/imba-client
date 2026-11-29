# Обновления IMBA без GitHub

Что меняется БЕЗ новой версии приложения:
- интерфейс и логика экранов — JSON в `public/app/ui/*.json` (см. `docs/sdui/FORMAT.md`);
- серверы, протоколы, транспорты — подписка из панели Remnawave;
- заставка — `public/app/splash/`.

Новая версия нужна для нового нативного кода: ядра (xray/sing-box), новые виды элементов, новая логика. Её
приложение находит само:
1. Собрать артефакты (GitHub Actions: macOS dmg, Windows, Android apk) и скачать их в одну папку.
2. `scripts/publish-update.sh <версия> <папка>` — заливает файлы в наше S3 (SeaweedFS на 38.45.81.83, контейнер
   `imba-dl-s3`, данные `/opt/imba-dl/data`, ключи `/opt/imba-dl/s3.json`) и пишет `release.json`.
   Файлы отдаются как `https://dl.imba.live/imba-app/<версия>/<файл>` через туннель Cloudflare `imba-dl`
   (IP сервера не светится, из РФ доступно). Анонимно можно только скачать файл: список и запись закрыты.
3. Положить `release.json` в `public/app/update/` сайта imba.run (ветка `fly-migration-test` репо imba-run) и в
   `~/IMBA/public/app/update/` (зеркало imba.live), `git push`.

Приложение проверяет `https://imba.run/app/update/release.json`, затем зеркало, затем релизы GitHub; файл выбирается
по имени (`…-macos-arm64.dmg`, `…-arm64-v8a.apk`, `…-windows-x64-installer.exe`) и сверяется с sha256 из манифеста.
Android ставит APK через системный установщик, Windows — установщиком или дельта-патчем, на macOS скачивается dmg.
iOS обновляется только через App Store / TestFlight.
