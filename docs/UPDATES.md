# Обновления IMBA без GitHub

Что меняется БЕЗ новой версии приложения:
- интерфейс и логика экранов — JSON в `public/app/ui/*.json` (см. `docs/sdui/FORMAT.md`);
- серверы, протоколы, транспорты — подписка из панели Remnawave;
- заставка — `public/app/splash/`.

Новая версия нужна для нового нативного кода: ядра (xray/sing-box), новые виды элементов, новая логика. Её
приложение находит само:
1. Собрать артефакты (GitHub Actions: macOS dmg, Windows, Android apk).
2. Выложить файлы туда, откуда их можно скачать без авторизации (публичный репозиторий релизов, S3/R2, свой сервер).
3. `python3 scripts/make-update-manifest.py <версия> <базовый URL файлов> <файлы...> > release.json`
4. Положить `release.json` в `public/app/update/` сайта imba.run (ветка `fly-migration-test` репо imba-run) и в
   `~/IMBA/public/app/update/` (зеркало imba.live), `git push`.

Приложение проверяет `https://imba.run/app/update/release.json`, затем зеркало, затем релизы GitHub; файл выбирается
по имени (`…-macos-arm64.dmg`, `…-arm64-v8a.apk`, `…-windows-x64-installer.exe`) и сверяется с sha256 из манифеста.
Android ставит APK через системный установщик, Windows — установщиком или дельта-патчем, на macOS скачивается dmg.
iOS обновляется только через App Store / TestFlight.
