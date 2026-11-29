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
`list` (строки из ответа API: `url` — GET-путь `/v1/...` с массивом объектов, `children` — шаблон одной строки,
поля строки как `{{item.<поле>}}`, `text`/`i18n` — что показать, если пусто), `scroll` (LazyColumn; `id:"main"` — основной список, его позиция запоминается), `grid` (`columns` 1–6).

## Элементы
- `text` — `text` или `i18n:{ru,en,...}`; `style` title|body|small|label; `size`, `bold`, `color`, `align`. В тексте `{{connection_status}}`, `{{servers_count}}`.
- `button` — `text`/`i18n`, `icon`, `variant` filled|tonal|outlined|text, `bg`, `color`, `action`.
- `icon` — `icon`, `size`, `color`. Имена: bolt settings public refresh close add home person account lock info bell link paste star share search check folder_add delete.
- `image` — `url` (только https и домены проекта, PNG/JPEG/WebP до 4 МБ).
- `divider`, `spacer` (`height`/`width`), `banner` (`text`, `subtitle`, `icon`, `bg`, `action`).
- `widget` — нативный виджет по имени (логика в приложении, расположение в JSON).

- `input` — поле ввода: `id` (ключ, по нему значение доступно как `{{form.<id>}}`), `variant` text|email|password|number,
  подпись `text`/`i18n`.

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
`mode_switch`, `connection_status` — обычные. «Ленивые» (только прямо внутри `scroll`, по одному на список):
`subscriptions_refresh`, `selection_bar`, `server_list`.
У `server_list` есть опция `"options": {"hide_add": "logged_in" | "always"}`: прячет карточки ручного добавления подписки/локации
(вошедшему в аккаунт подписка подгружается сама).

## Действия (белый список) `action: { "name": ..., "url": ..., "screen": ... }`
connect_toggle, auto_connect, open_add_sheet, open_settings, open_logs, paste_clipboard, refresh_subscriptions, copy_config, exit.
- `open_url` — `url`, только https и домены imba.run/imba.live/usdc.lu/t.me/vk.com/vk.ru.
- `open_screen` — `screen`: открывает поверх главной полноэкранный JSON-экран (`login`, `cabinet`, свои); `back` закрывает.
- `login` — вход через СИСТЕМНЫЙ браузер (Google/VK не пускают встроенный): PKCE, `url` — необязательный сайт
  (по умолчанию https://www.imba.live; можно указать https://www.imba.run), возврат по `yptun://login?code=..&state=..`
  и обмен кода на токен (`POST api.imba.live/v1/auth/app/exchange`).
- `login_code` — окно ввода 8-значного кода из `/app` в @imba_run_bot (обмен без verifier).
- `logout` — выйти. `open_cabinet` — страница сайта (`url` — путь, напр. `/dashboard/billing/topup`): на Android во встроенном
  окне, на десктопе пока в системном браузере (https://www.imba.run + путь).
Неизвестное имя действия ничего не делает.

## Данные аккаунта в текстах
После входа в `{{...}}` доступны скалярные поля `/v1/me` как `{{me_email}}`, `{{me_balance}}`, `{{me_plan_name}}`,
`{{me_plan_expires_at}}`, `{{me_name}}`. Условия `logged_in: true|false` показывают блоки только вошедшим / гостям.
Нераскрытые `{{...}}` выводятся пустыми. Токен хранится в `~/.imba/keep_token` (права только владельцу).
Ссылки подписок аккаунта (`/v1/me/vpn`) импортируются автоматически, один раз на ссылку.

## Запрос к API из JSON: действие `api`
Формы (вход, регистрация, восстановление пароля, промокод, покупка) описываются данными, без обновления приложения:
```json
{ "name": "api", "url": "/v1/auth/login", "method": "POST",
  "body": { "email": "{{form.email}}", "password": "{{form.password}}" },
  "login": true, "success_text": "…", "error_text": "…",
  "then": { "name": "open_screen", "screen": "cabinet" } }
```
- `url` — только путь `/v1/...` на https://api.imba.live; токен аккаунта прикладывается сам.
- `login: true` — взять `token` из ответа и войти. `then` выполняется только при успехе (цепочки: регистрация → вход).
- Ошибка показывается внизу экрана: `error_text` или понятный текст по ответу сервера.

## Порядок запуска: `gate` в корне экрана home
`"gate": { "screen": "login", "when": { "logged_in": false, "platform": ["desktop"] }, "after_login": "cabinet", "auth_screens": ["register"] }` —
после заставки открыть `screen`, после входа с него (или с `auth_screens`) перейти на `after_login`, кнопка `back` ведёт на главную.

## Ещё про действия
- `api` + `open: "payment_url"` — открыть ссылку из ответа (только https), напр. страницу оплаты счёта `/v1/payments/invoice`.
- `refresh_account` — перечитать профиль (баланс, тариф) и подписки аккаунта.
- `on_open` в корне экрана — действие при открытии экрана (обычно `refresh_account`).
- `open_screen` кладёт текущий экран в стек, `back` возвращает на предыдущий (с пустого стека — на главную).

Пример — тарифы: `list` с `url: /v1/me/vpn/tariffs`, в строке кнопка
`{ "name": "api", "url": "/v1/me/vpn/purchase", "body": { "months": "{{item.months}}", "server_id": "<id>" } }`.

## Условие по данным: `show_if`, действие `set`
- `show_if` у любого узла: показать, только если после подстановки шаблонов получилось `true`, либо `A==B` / `A!=B`.
  Пример: карточка акции `"show_if": "{{item.available}}"`, подсветка выбранного сервера `"{{form.server}}=={{item.id}}"`.
- `set` — записать значение в поле формы: `{ "name": "set", "key": "server", "value": "{{item.id}}" }`.
- `list` с ответом-объектом (не массивом) показывает одну строку: так выводятся предложения вроде `/v1/me/vpn/first-month-offer`.
- `options: {"select_key": "server", "select_field": "id"}` у `list`: выбрать первую строку по умолчанию.

Цены, акции, список серверов в JSON НЕ пишутся: они приходят из API (тот же источник, что у бота и сайта).

## Шапка и мелочи
- `icon_button` — иконка-кнопка: `icon`, `action`, `text` (подсказка для экранных чтецов).
- Виджеты частей шапки: `logo`, `bell` (бейдж + общий чат), `overflow_menu` (⋮). Старый `app_bar` целиком тоже работает.
- `list` + `columns: 2` — строки сеткой (карточки тарифов в две колонки, одинаковой высоты).

- `menu` — кнопка ⋮ с выпадающим списком: `children` — пункты (`button` с `text`/`i18n`, `icon`, `action`) и `divider`.

## Списки из каталога, значки-вкладки
- `list` теперь понимает адрес с «указателем»: `/v1/me/esims/catalog#FR.prices` берёт часть ответа; в адресе работают `{{form.x}}`.
  Строки: массив объектов; объект объектов (каталог по странам, `{{item.key}}` — ключ); объект простых значений
  (цены по размеру пакета: `{{item.key}}`, `{{item.value}}`); любой другой объект — одна строка. Вложенное — `{{item.prices.5}}`.
- Действия `switch_screen` (заменить экран без стека) и `home` (на главную); `set` может иметь `then`.
- `me_esims_count`, `me_cards_count` — сколько eSIM и карт у аккаунта (серые значки в верхней полоске, пока 0).
- Экран, который не удалось загрузить, сам возвращает на главную.

## Значки и полоска
- `icon` с именем `country:XX` — круглый цветной флаг страны по ISO-коду (`country:{{item.key}}`), с чёрным кольцом.
- Свои линейные SVG-значки: vpn, sim, card, support, ticket, done, undo, bypass (замок в круговой стрелке = обход блокировок).
- `progress` — полоска: `value`, `max` (с шаблонами), цвет `color`, высота `size`.
- Эмодзи в экранах не используем: только значки.
- `qr` — QR-код, рисуется в приложении: `text` (с шаблонами, напр. `{{item.activation_code}}`), `size`. До 213 байт, коррекция M.
- Действие `copy` — скопировать `text` (с шаблонами) в буфер обмена.
- «Мои eSIM»: серая неактивная карточка, пока eSIM нет (`show_if: {{me_esims_count}}==0`); у купленной — флаг, объём, расход, статус, QR активации, код и кнопка копирования.
