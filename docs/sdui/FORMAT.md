# IMBA — интерфейс из JSON (Server-Driven UI)

Экран приложения описывается файлом `public/app/ui/<экран>.json` на сайте. Приложение:
1. рисует последнюю скачанную копию (кэш на диске), если её `rev` больше, чем у встроенной; иначе встроенную
   (`composeResources/files/ui/<экран>.json`); если и её нет — старый код экрана;
2. при запуске докачивает файл (ETag/304) сначала с `https://imba.run/app/ui/`, затем с зеркала `https://imba.live/app/ui/`;
3. битый файл, `schema` новее приложения, размер > 256 КБ, > 500 узлов, глубина > 24, scroll в scroll,
   повтор «ленивого» виджета, отсутствие обязательных виджетов (`home`: `connect_button`, `server_list`) — файл игнорируется.

Неизвестные поля и неизвестные типы узлов пропускаются. Исполняемого кода в JSON нет: только данные.
Предпросмотр без сборки: `docs/sdui/preview.html` (запустить `python3 -m http.server` в корне репозитория).

## Корень
`{ "schema": 1, "rev": 1, "screen": "home", "top": [...], "body": [...], "bottom": [...] }` — три слота Scaffold.
Поднимайте `rev` при каждой правке, иначе приложение с таким же встроенным `rev` останется на встроенной копии.

## Контейнеры
`column`, `row`, `box` (`align`: top_start|top_center|top_end|center|center_start|center_end|bottom_*), `card`,
`scroll` (LazyColumn; `id:"main"` — основной список, его позиция запоминается), `grid` (`columns` 1–6).

## Элементы
- `text` — `text` или `i18n:{ru,en,...}`; `style` title|body|small|label; `size`, `bold`, `color`, `align`. В тексте `{{connection_status}}`, `{{servers_count}}`.
- `button` — `text`/`i18n`, `icon`, `variant` filled|tonal|outlined|text, `bg`, `color`, `action`.
- `icon` — `icon`, `size`, `color`. Имена: bolt settings public refresh close add home person account lock info bell link paste star share search check folder_add delete.
- `image` — `url` (только https и домены проекта, PNG/JPEG/WebP до 4 МБ).
- `divider`, `spacer` (`height`/`width`), `banner` (`text`, `subtitle`, `icon`, `bg`, `action`).
- `widget` — нативный виджет по имени (логика в приложении, расположение в JSON).

## Общие поля
Размеры в dp: `padding`, `padding_h/v/start/end/top/bottom`, `width`, `height`, `max_width`, `fill` (width|height|both), `weight`
(в row/column/grid), `spacing`, `align` (поперёк), `arrange` (вдоль: start|center|end|between|around), `radius`, `bg`.
Цвет: `#RRGGBB`, `#AARRGGBB` или токен: primary onPrimary primaryContainer secondaryContainer surface surfaceHigh
surfaceLow background onSurface onSurfaceVariant outline error. `action` у любого узла делает его нажимаемым.

## Условия показа `when` (все указанные должны совпасть)
`platform` [android|desktop|ios|mobile], `theme` dark|light, `logged_in`, `has_subscription`, `connected`,
`lang` [ru,en,...], `min_width`/`max_width` (dp окна), `layout` wide|narrow.

## Виджеты home
`app_bar`, `update_banner`, `free_servers_strip`, `nav_bar`, `connection_timer`, `connect_button`, `session_chip`,
`mode_switch`, `connection_status` — обычные. «Ленивые» (только прямо внутри `scroll`, по одному на экран):
`subscriptions_refresh`, `selection_bar`, `server_list`.

## Действия (белый список) `action: { "name": ..., "url": ... }`
connect_toggle, auto_connect, open_add_sheet, open_settings, open_logs, open_url (`url`, https, imba.run/imba.live/usdc.lu/t.me/vk.com),
paste_clipboard, refresh_subscriptions, copy_config, exit. Зарезервированы для фазы 2: open_cabinet, login, login_code, logout, open_screen, back.
Незнакомое имя действия ничего не делает.
