# Магазин приложений ГУ — план

Статус: **в разработке** (MVP: модуль `:store`, каталог, установка Intent, кнопка из Monitor OTA).

Отдельное Android-приложение — витрина и установщик экосистемы TBox на ГУ Jetour
Dashing (A9 mbCAN / A10 VHAL). Хостинг артефактов: **Яндекс.Диск** AppStore
(каналы `release` / `dev`, те же пути что OTA Monitor) с **зеркалом на облаке Mail.ru**.

Связанные документы:

| Документ | Роль |
|----------|------|
| [ROAD_MAPS_HOSTING_RU.md](ROAD_MAPS_HOSTING_RU.md) | Публичный share, `yandex-disk:`, `catalog.json` |
| [USER_GUIDE_RU.md](USER_GUIDE_RU.md) | Текущая OTA-вкладка Monitor |
| [HEAD_UNITS_DEVICE_NOTES_RU.md](HEAD_UNITS_DEVICE_NOTES_RU.md) | Файрвол A10, `/data`, dexopt |
| [SYSTEMUI_A9_DISABLE_RU.md](SYSTEMUI_A9_DISABLE_RU.md) | DCLInstall / rootsvc / окружение A9 |
| [MQTT_APK_RU.md](MQTT_APK_RU.md), [CAMD_RU.md](CAMD_RU.md), [VOICE_APK_RU.md](VOICE_APK_RU.md) | Сайдлоад-приложения без своей OTA |
| [BRANCHING.md](BRANCHING.md) | Ветки `preRelease` / `master` |

---

## 0. Зафиксированные решения

| Тема | Решение |
|------|---------|
| Форма | **Отдельный APK**, не вкладка внутри Monitor |
| Имя / package | **Dashing Store** / `vad.dashing.store` (модуль `:store`) |
| Каналы | Имена **release / development** как у OTA Monitor; отдельный share AppStore |
| Public key магазина | `https://disk.yandex.ru/d/KDaHLxbFtPAjYA` (`BuildConfig.STORE_PUBLIC_KEY`) — тот же, что OTA Monitor (APK); карты на legacy OTA share |
| Зеркало Mail.ru | `https://cloud.mail.ru/public/o49B/3BR5ZvGXA` (`STORE_MAILRU_PUBLIC_URL`, weblink `o49B/3BR5ZvGXA`) |
| Раскладка на share | `/release/apps/…`, `/dev/apps/…` (каталог: `/release/apps/catalog.json`) — **одинаково** на Яндексе и Mail.ru |
| Хостинг | Яндекс.Диск primary; Mail.ru Cloud — **зеркало 1:1** той же раскладки |
| Состав каталога | Приложения экосистемы **и сторонние проверенные** APK |
| Лаунчер DCL | Пакет `ras.dashing.tbox.launcher` **не собирается** в этом репо; разработчику даём доступ к папке публикации на Диске |
| DCLInstall | Остаётся отдельным инструментом окружения A9; магазин **раздаёт** его APK, но не повторяет hide SystemUI / dealer mode |
| OTA Monitor | Клиент ≥1.2.29 читает AppStore: `/release\|dev/apps/tbox-monitor/version.json` (`KDaHLxbFtPAjYA` + Mail.ru, `UpdateCloudFacade`). **Публикация до cutover флота — dual-write:** `tools/build_ota_release.py` пишет и в legacy OTA root (`…/release\|dev/version.json`), и в AppStore `…/apps/tbox-monitor/` (отключить legacy: `--no-legacy`). Карты — legacy release share (`UPDATE_RELEASE_PUBLIC_KEY`) |
| Платежи / аккаунты / отзывы | **Вне скоупа** |
| RuStore | Не цель; свой каталог |
| День/ночь Compose | С 0.2.5 — Settings ГУ (A9/A10) через `shared/daynight`, как TBM; не `uiMode`. С 0.2.7 — sync-seed `StateFlow` до первого кадра (без light-flash). Палитра Store своя; XML `values-night` вторичен |

---

## 1. Зачем отдельное приложение

Monitor обновляется сам через вкладку OTA (`UpdateRepository`,
`UpdateCloudFacade` / `YandexDiskClient` + `MailRuCloudClient`, `ApkInstaller`
через `Intent` + FileProvider), читая `version.json` карточки `tbox-monitor` на
AppStore share. MQTT, camd, voice, DCLInstall, утилиты A10 — только сайдлоад
или через Store. Картпакеты остаются на **legacy** OTA release share
(`/maps/catalog.json`, не AppStore).

Магазин закрывает разрыв: один UI для списка, скачивания, проверки и установки
нескольких пакетов + проверенных сторонних, без раздувания Monitor и без
дублирования OTA-логики в каждом APK.

---

## 2. Цели MVP

1. На ГУ открыть магазин → увидеть каталог (с фильтром A9/A10).
2. Скачать APK с Яндекс.Диска → проверить sha256 (+ packageName, опционально cert) → установить.
3. Показать «установлено» / «есть обновление» / «не для этой ГУ».
4. Канал release / development — те же public key, что у Monitor.
5. В каталоге: **Dashing Store** (`tbox-store`), Monitor, MQTT, camd, DCLInstall, лаунчер DCL + минимум один слот под стороннее проверенное приложение (схема полей готова сразу).
6. Bootstrap: первая установка магазина с USB / из инструкции; из Monitor — кнопка «Все приложения» (если магазин уже стоит). Дальше Store **обновляет сам себя** из той же карточки `tbox-store` (ru/en APK), без отдельного OTA-канала.
7. Windows-менеджер каталога знает `tbox-store` в seed: при открытии папки Яндекс.Диска дописывает запись, если её ещё нет; публикация — «Заменить APK…» как у остальных (то же дерево пишется в Mail.ru).

Вне MVP (фаза 2+):

- voice, dataresize, usbaudio, fwunlock, winpatch в витрине;
- тихие фоновые проверки обновлений;
- свёртка OTA-вкладки Monitor в «открыть магазин»;
- root-`pm install` / авто-dexopt как в DCLInstall. С 0.2.11 тихая установка без root: `pm install` в той же localhost ADB-сессии, что у кнопки «Компилировать», и только если пользователь согласился компилировать сразу.

---

## 3. Архитектура

```text
Яндекс.Диск AppStore share  https://disk.yandex.ru/d/KDaHLxbFtPAjYA
  /release/apps/catalog.json ──► Store APK (канал Релиз)
  /release/apps/<id>/version.json + *.apk
  /dev/apps/…                 ──► канал Разработка
         │
         ├─ download (YandexDiskClient / public API)
         ├─ verify (sha256, packageName, signingCertSha256?)
         ├─ install (Intent + FileProvider; REQUEST_INSTALL_PACKAGES)
         │    если localhost ADB магазина доступен — вопрос про compile;
         │    «да» → pm install в той же ADB-сессии, затем speed, свой результат
         └─ optional: dexopt speed (кнопка на карточке; с 0.2.11 ещё по вопросу при установке)

Mail.ru Cloud ── https://cloud.mail.ru/public/o49B/3BR5ZvGXA
               зеркало 1:1 (weblink `o49B/3BR5ZvGXA`; listing API
               `GET https://cloud.mail.ru/api/v2/folder?weblink=…`)
```

OTA Monitor читает ту же карточку `tbox-monitor` на AppStore share
(`/release|dev/apps/tbox-monitor/version.json`) через `UpdateCloudFacade`
(Яндекс→Mail.ru). Store читает каталог и все карточки через `StoreCloudFacade`.

Клиентский fallback Store: `StoreCloudFacade` + общий `MailRuCloudClient`
(`shared/mailru`, weblink `o49B/3BR5ZvGXA`; тот же класс у Monitor OTA).
В UI магазина источник: Авто (Яндекс→Mail.ru) / только Яндекс / только Mail.ru.
Monitor OTA всегда в режиме Авто.

Переиспользовать из Monitor (вынести в общую библиотеку или скопировать тонкий
слой в `:store` на первом шаге, рефакторинг — следом):

| Компонент | Сейчас | Роль в магазине |
|-----------|--------|-----------------|
| `YandexDiskClient` | `update/` | Download + metadata |
| `UpdateManifest` / `version.json` | один пакет Monitor | Per-app манифест |
| `ApkVerifier` | sha256 + package | То же + cert whitelist |
| `ApkInstaller` | Intent | То же |
| `InstallPermissionHelper` | unknown sources | То же |
| `RoadMapRemoteUrl` (`yandex-disk:`) | карты | Пути к APK/иконкам в catalog |

DCLInstall (`tools/dcl_install/`) **не** становится магазином: там hardcoded
пакет лаунчера, root `pm install`, hide SystemUI, dealer mode. В магазине две
отдельные карточки:

1. **DCL Launcher** (`dcl-launcher`) — обычная установка/обновление лаунчера
   без DCLInstall (Intent + FileProvider, как у остальных приложений).
2. **DCL Install** (`dclinstall`) — ставит сам установщик окружения; APK
   лаунчера прикреплён как **файл карточки** (`downloads` / `apps/dclinstall/files/`).
   На карточке Store список файлов и кнопка «Скачать» у каждого; файлы
   сохраняются в **Загрузки/<папка>/** только по запросу пользователя
   (не вместе с установкой APK), чтобы выбрать лаунчер внутри DCLInstall.

---

## 4. Раскладка на Диске

Публичный корень **AppStore** (Monitor OTA APK + витрина Store; карты — на legacy share):

```text
AppStore/                         # https://disk.yandex.ru/d/KDaHLxbFtPAjYA
  release/
    apps/
      catalog.json                # витрина (источник истины)
      catalog.meta.json           # менеджер: sections + apps metadata
      tbox-monitor/
        version.json
        changelog.ru.txt          # опционально
        changelog.en.txt
        icon.png                  # карточка: только release
        tbox_monitor-….apk
      …
  dev/
    apps/
      catalog.json                # dual-write копия release (старые клиенты)
      tbox-monitor/
        version.json              # может отличаться от release
        changelog.*.txt
        *.apk
        # icon/files зеркалятся из release при публикации менеджером
```

**Карточки** (описание, sections, icon, downloads) — только из **release**.
Канал development в Store меняет только version/APK/changelog; если в `dev`
нет манифеста — новый клиент падает на release. Отдельных «dev-карточек» нет.

**Совместимость со старым Store:** менеджер пишет тот же `catalog.json` в
`dev/apps/`, зеркалит icon/files и при отсутствии `dev/.../version.json`
копирует release version+APK. Старый клиент на канале «Разработка» продолжает
видеть витрину.

Legacy OTA shares (`v-6n17wSRbVQsw` release / `yuvH_9cdzyOoBg` development):
**карты** (`/maps/…` на release) и **переходный dual-publish** APK/`version.json`
в корне `release/` / `dev/` для старых клиентов. Новый клиент Monitor APK с
этих корней не читает. После cutover флота — только AppStore (`--no-legacy`).
Зеркало Mail.ru AppStore: та же относительная структура.

### 4.1. `apps/catalog.json` (схема)

```json
{
  "schemaVersion": 1,
  "publishedAt": "2026-11-21T12:00:00Z",
  "sections": [
    {"id": "app", "title": "Приложения", "titleEn": "Apps"},
    {"id": "tool", "title": "Инструменты", "titleEn": "Tools"}
  ],
  "apps": [
    {
      "id": "tbox-monitor",
      "packageName": "vad.dashing.tbox",
      "title": "TBox Monitor",
      "titleEn": "TBox Monitor",
      "summary": "Телеметрия, поездки, панели, CAN",
      "summaryEn": "Telemetry, trips, panels, CAN",
      "publisher": "TBox",
      "hu": ["a9", "a10"],
      "sections": ["app"],
      "icon": "yandex-disk:/apps/tbox-monitor/icon.png",
      "manifest": "yandex-disk:/apps/tbox-monitor/version.json",
      "signingCertSha256": ["…"],
      "minStoreVersionCode": 1,
      "grantPermissions": [
        {"kind": "pm", "name": "android.permission.ACCESS_FINE_LOCATION"},
        {"kind": "appops", "name": "SYSTEM_ALERT_WINDOW"}
      ]
    },
    {
      "id": "dclinstall",
      "packageName": "vad.dashing.dclinstall",
      "title": "DCL Install",
      "titleEn": "DCL Install",
      "summary": "Окружение DCL на A9",
      "summaryEn": "DCL environment on A9",
      "publisher": "TBox",
      "hu": ["a9"],
      "sections": ["tool"],
      "manifest": "yandex-disk:/apps/dclinstall/version.json",
      "downloads": {
        "folder": "DCL Launcher",
        "files": [
          {"name": "dcl-launcher-….apk", "sha256": "…", "sizeBytes": 31457280}
        ]
      }
    }
  ]
}
```

| Поле | Смысл |
|------|--------|
| `sections` (top-level) | Разделы витрины: `id`, `title`, опционально `titleEn` |
| `title` / `summary` | Название и описание **на русском** (обязательный смысл для старых клиентов Store; без `title` карточка не парсится) |
| `titleEn` / `summaryEn` | Опционально: английские название и описание. Старый Store игнорирует. Новый Store выбирает по **выбранному языку APK** карточки (`ru`/`en` picker), не по flavor самого Store: для `en` предпочитает `*En`, иначе fallback на `title`/`summary`; для `ru` — наоборот. Пустое preferred → другое; оба пустые → пустая строка |
| `hu` | Фильтр по типу ГУ (`a9` / `a10`) |
| `sections` (per-app) | Id разделов, в которых показывается карточка (можно несколько) |
| `signingCertSha256` | Белый список отпечатков (lowercase hex); несовпадение → отказ. Менеджер каталога заполняет из APK (`apksigner` / `keytool`); пустой = проверка cert на клиенте выключена |
| `manifest` | Путь к per-app `version.json` (тот же формат, что `UpdateManifest`) |
| `downloads` | Опционально: `{folder, files[]}` — файлы карточки из `apps/<id>/files/`; на карточке список + «Скачать» у каждого → `Download/<folder>/` (не авто при установке APK) |
| `installMode` | `hu` (по умолчанию) — ставить на ГУ; `phone` — карточка на ГУ показывает QR (публичная страница APK) и кнопку «Скачать в Загрузки», без установки на ГУ. Для `:phone` / `vad.dashing.tbox.phone` |
| `grantPermissions` | Опционально: подготовленный список для кнопки Store «Выдать все разрешения». Элемент: `{"kind":"pm","name":"android.permission.…"}` или `{"kind":"appops","name":"SYSTEM_ALERT_WINDOW"}`. Менеджер и `build_apps_catalog.py` пишут поле из `catalog.meta.json`. При «Заменить APK» список заполняется из `uses-permission` APK, только если на карточке он ещё пуст: остаются runtime/development (`MANAGE_ACTIVITY_STACKS`, `ACTIVITY_EMBEDDING`) и special AppOps, без normal и signature/privileged. `GET_APP_OPS_STATS` в список не входит: в репозитории он выдаётся только root-скриптом, выдачу `pm grant` из ADB shell без root показать нельзя. Старый Store поле игнорирует. Пустой список — кнопки нет |
| changelog-файлы | `apps/<id>/changelog.ru.txt` и `changelog.en.txt` (UTF-8). Store грузит при открытии карточки (язык UI → fallback другой язык) |

Миграция менеджера / `build_apps_catalog.py --migrate`: если `titleEn`/`summaryEn` пусты — копирует из `title`/`summary` (ru→en), dry-run и запись как у channel migrate; dual-write `catalog.json` в release и dev без изменений.

Не пишутся: `origin`, `verified`, `reviewNotes`, `category`,
`copyApkToDownloadsAppId`, короткий `changelog` в `version.json`.

Per-app `version.json`: `schemaVersion`, `releases[]` с
`versionCode`, `versionName`, `flavor`, `apkFileName`,
`sha256`, `apkSizeBytes`, `publishedAt`,
`minSupportedVersionCode`.

- Flavor только **`ru` / `en`** (два APK или один). Клиент: предпочитаемый
  язык → другой язык → первая запись. Legacy `default`/`all` читаются как `ru`.
- Windows-менеджер: «Заменить APK…» (release) и «Загрузка APK dev»; спрашивает
  ru/en и **не** удаляет APK другого языка.

### 4.2. Сторонние проверенные приложения

- В каталог только после ручной проверки на целевых ГУ (сеть/файрвол A10,
  тач, не перехват HOME, размер, подпись стабильна).
- Отдельный `id` и папка `apps/<id>/`; APK и `version.json` кладёт куратор
  каталога (не обязательно автор приложения).
- Обязательны `publisher` и pin `signingCertSha256`; разделы — по желанию.
- Обновления стороннего APK с **другой** подписью → как сейчас у DCLInstall:
  только через удаление (данные пользователя предупредить).
- Не цель MVP: произвольная загрузка APK пользователем «с URL».

### 4.3. Лаунчер DCL, DCLInstall и доступ разработчику

- Пакет лаунчера: `ras.dashing.tbox.launcher` (`id`: `dcl-launcher`) — в
  витрине как обычное приложение: скачать / обновить без DCLInstall.
- Пакет установщика: `vad.dashing.dclinstall` (`id`: `dclinstall`) — при
  «Скачать» / «Получить» магазин:
  1. готовит APK DCLInstall к установке;
  2. сохраняет файлы карточки (APK лаунчера) в
     `Download/<папка>/` (имя из менеджера, например `DCL Launcher`);
  3. пользователь запускает DCLInstall и выбирает этот APK из Загрузок.
- Публикация лаунчера: папка `apps/dcl-launcher/` на обоих каналах (или только
  `release/`, если dev ведёт сам разработчик в `dev/apps/dcl-launcher/`).
- Разработчику лаунчера выдаётся доступ к соответствующим папкам Яндекс.Диска
  (и при зеркале — к Mail.ru), чтобы он сам выкладывал APK + обновлял
  `version.json` по согласованному шаблону.
- Куратор каталога добавляет/правит запись в `apps/catalog.json` (или
  доверяет скрипту / GUI `tools/appstore_manager/`).
- Совместимость подписи с уже установленным лаунчером на машинах пользователей
  — ответственность публикатора; в `signingCertSha256` фиксируем ожидаемые
  отпечатки (в т.ч. смена en/ru ключей, известная из [HU_PERF_TESTS_RU.md](HU_PERF_TESTS_RU.md)).

---

## 5. Клиент магазина

### 5.1. UI MVP

1. Список приложений (иконка, название, статус); чипы разделов и пагинация
   по 10; без бейджа «стороннее».
2. Карточка: описание, publisher, разделы, размер, changelog, файлы в
   Загрузки, HU, кнопки Скачать / Обновить / Открыть.
3. Настройки: канал release/dev (APK/changelog; карточки всегда с release);
   источник Яндекс / Mail.ru / авто.
4. Пустое состояние / ошибка сети с понятным текстом (A10: намёк на файрвол).
5. Список карточек: две колонки, когда ширина панели каталога ≥ 1100 dp (полноэкран ГУ 1920 dp и окно лаунчера A10 1327 dp); иначе одна колонка. Содержимое карточки то же.
6. **«Скачать APK в Загрузки»** у каждого приложения (с 0.1.2): тот же
   download + verify, затем копия в публичные Загрузки (MediaStore на Q+;
   на ≤ P — каталог как у Monitor `…/Download` + `WRITE_EXTERNAL_STORAGE`;
   стоковые «Загрузки» Android 9 показывают файлы папки напрямую, `MediaScanner`
   — для файловых менеджеров на MediaStore), APK из кэша удаляется. Кнопка «Получить» /
   «Обновить» кладёт APK только во внутренний кэш для установщика и **не**
   дублирует в Загрузки. Сценарий:
   скачать на телефоне → поставить на ГУ с флешки. Доступно и для приложений
   «не для этой ГУ». Если магазин запущен не на ГУ (`HuKind.UNKNOWN`: нет ни
   `com.wt.launcher3`, ни `com.adayo.launcher`, в том числе скрытых), главная
   кнопка — «В Загрузки», установка на само устройство — запасная.

### 5.2. Установка и ГУ-ограничения

| Тема | Поведение MVP |
|------|----------------|
| Unknown sources | `REQUEST_INSTALL_PACKAGES` + проверка `canRequestPackageInstalls` |
| Open (установленное) | Если установлен и жив DCL (`ras.dashing.tbox.launcher`) — Binder `launchApp(mode=app_area)` через `content://ras.dashing.tbox.launcher.api` (`StoreDclAppLauncher`, как Monitor `DclAppLaunchHelper`); иначе / при Unavailable / crash / `forbidden` — обычный `startActivity` по launch-intent. DCL должен принимать callingPackage `vad.dashing.store` (см. [DCL_LAUNCHER_API_FOR_VENDOR_RU.md](DCL_LAUNCHER_API_FOR_VENDOR_RU.md)) |
| Install API | По умолчанию Intent + FileProvider (как Monitor OTA). С 0.2.11: после «Установить» тихая проверка ADB — порт `127.0.0.1:5555` открыт и ключ магазина уже разрешён (`adb_authorized`, как при чтении статуса компиляции). TCP не поднимается и сессия ADB не открывается, поэтому диалог «Разрешить отладку» на «Установить» не показывается; кнопка «Компилировать» по-прежнему может его запросить. Если ключ ещё не разрешён или проверка не уложилась в 5 с — системный установщик. Есть «Отменить». Вопрос не задаётся не на ГУ, при самообновлении Store, пока идёт ручная компиляция и для APK > 250 МБ. «Да»: staging в `Android/data/.../store-adb-install/`, shell копирует APK в `/data/local/tmp`, копия staging удаляется сразу после `cp`, `pm install -r` без `su`, затем `rm -f` временного APK в той же сессии (и перед `cp`, и в `finally`); затем `cmd package compile -m speed -f`; свой «Открыть»/«Готово» после компиляции. Окно можно свернуть в фон; на карточке того же приложения «Получить» / «Обновить» и скачивание в Загрузки в это время недоступны. Сбой `pm` показывает причину и предлагает системный установщик. «Нет» — системный установщик. Автокомпиляции без вопроса нет (решение 23.11.2026) |
| Подпись | Жёсткий отказ, если текущий signer (`apkContentsSigners`) ∉ `signingCertSha256` (override только у публикатора / `allow_cert_change` в менеджере). Сертификат читает только PackageManager с проверкой подписи; на API 28–29 (ГУ) `getPackageArchiveInfo` собирает сертификаты лишь с флагом `GET_SIGNATURES` — без него `signingInfo == null` и до 0.1.4 падало каждое приложение с pin. Для установки на это устройство — отказ сразу после скачивания, если package уже стоит с несвязанным ключом (ключ, сменённый через rotation v3, конфликтом не считается). Сообщения локализованы (не сырой английский IOException) |
| Grant permissions | С 0.2.12 на карточке уже установленного приложения (только ГУ, не `installMode: phone`) кнопка «Выдать все разрешения», если после фильтра по `Build.VERSION.SDK_INT` в `grantPermissions` остаётся хотя бы один пункт и тихая проверка ADB как у вопроса о компиляции: порт 5555 открыт и ключ магазина уже разрешён. Пункты новее API ГУ (на обеих линейках API 28) пропускаются и не считаются ошибкой; `minSdk` из установленного APK не читается. TCP не поднимается, диалог отладки не показывается, установка без ADB не блокируется. По нажатию Store шлёт только команды из отфильтрованного списка (`pm grant` / `appops set … allow`) в той же localhost ADB-сессии без `su`. Development-права `MANAGE_ACTIVITY_STACKS` и `ACTIVITY_EMBEDDING` выдаются. Манифест установленного APK не читается и «все uses-permission» не выдаются. Signature/privileged из списка пропускаются. Результат выдачи показывается и если ADB после нажатия пропал. Между командами есть «Отменить» и общий срок 30 с; обрыв возвращает уже выданное число. Живая выдача на ГУ в облачной сборке не проверялась |
| Dexopt | С 0.1.2 — блок «Компиляция» в карточке установленного приложения (только на ГУ). Статус при открытии карточки читается из `compiler-filter` в заголовке `oat/<isa>/base.odex` (без ADB); если файл не читается — через `dumpsys package <pkg>`, но только когда ADB по сети уже открыт и ключ магазина уже разрешён (без перезапуска adbd и диалога отладки). Кнопка «Компилировать» — `cmd package compile -m speed -f` фоново (команда из `AppDexoptCodec` Monitor) через свой ADB на 127.0.0.1:5555 (`:adbcore`); если TCP был выключен, магазин включает его на время компиляции и опроса (до 10 мин) и выключает обратно. APK > 250 МБ не компилируются. Автозапуска после каждой установки без вопроса нет (решение 23.11.2026). С 0.2.11 при доступном ADB магазин спрашивает и по «Да» компилирует сразу после тихой установки, до своего «Открыть» |
| A10 firewall | Магазин должен быть в whitelist / чиниться runtime iptables; иначе каталог не скачается. Документировать зависимость от Monitor/`fwunlock` |
| `/data` | Перед закачкой проверить свободное место (критично на стоковом A10 ~2 GiB) |
| Root | Не требовать для MVP |

### 5.3. Фильтр витрины (ориентир)

| id | A9 | A10 | MVP |
|----|----|-----|-----|
| tbox-monitor | ✓ | ✓ | да |
| mqtt | ✓ | ✓ | да |
| camd | ✓ | ✗ | да |
| dclinstall | ✓ | ✗ | да |
| dcl-launcher | ✓ | ✗ | да |
| сторонние | по полю `hu` | по полю `hu` | да (схема + ≥0 записей) |
| voice | ✓ | ✓ | фаза 2 |
| dataresize / usbaudio / fwunlock / winpatch | ✗ | ✓ | фаза 2 (`oneshot`) |
| phone | ✓ (QR + Загрузки) | ✓ (QR + Загрузки) | да (`installMode: phone`) |

---

## 6. Публикация и инструменты

1. **GUI наполнения (Windows):** `tools/appstore_manager/` — две локальные
   sync-папки (Яндекс.Диск и Mail.ru), без channel switcher: карточки из
   release, dual Changelog/APK, вкладка APKs с cert per APK, dual-write
   `catalog.json` + миграция `default`→`ru`. Инструкция:
   `tools/appstore_manager/ИНСТРУКЦИЯ.md`.
2. CLI: `tools/build_apps_catalog.py --root …/AppStore --migrate` (dry-run) /
   `--migrate --write` (apply; dual-write; та же библиотека `appstore_catalog.py`).
   Без `--write` миграция файлы не трогает.
3. Для first-party Gradle-модулей: копировать APK в `apps/<id>/` (GUI или
   вручную), versionCode/versionName в диалоге замены APK.
4. Для DCLInstall / blank wallpaper: committed APK из `tools/…` / `build.ps1`.
5. Лаунчер и сторонние: кладут APK в свою папку (доступ на Диске) или через GUI.
6. Зеркало Mail.ru: менеджер пишет то же дерево `release/apps` / `dev/apps`
   во вторую локальную sync-папку и удаляет там файлы, которых нет в дереве
   Яндекс.Диска. Ручное копирование не нужно. Публичная ссылка:
   `https://cloud.mail.ru/public/o49B/3BR5ZvGXA`.
7. Bundled fallback catalog в APK — не обязателен в MVP.

---

## 7. Интеграция с экосистемой

| Компонент | Изменение |
|-----------|-----------|
| Monitor | Кнопка/пункт «Dashing Store» (implicit Intent / package); OTA вкладка пока жива |
| MQTT / camd / voice docs | Дистрибуция: «через Dashing Store» вместо «только USB» |
| DCLInstall | Без слияния; магазин отдаёт APK |
| `:fwunlock` / iptables | Документировать, что магазину нужен исходящий HTTPS к API Яндекса/Mail.ru |
| AGENTS.md / README | Упомянуть модуль `:store` после появления кода |

---

## 8. Безопасность

- Публичные share только на чтение; mapping/keystore на Диск не класть.
- Каталог — источник истины по составу каталога и cert pin; клиент не ставит
  APK вне записей каталога.
- Третьи стороны: только проверенные; смена cert = новая рецензия.
- Целостность: sha256 из `version.json` обязателен до `install`.
- Не логировать временные download URL дольше сессии.

---

## 9. Этапы

| # | Этап | Результат |
|---|------|-----------|
| 1 | Спека на Диске | Share AppStore + пустые `release/apps`, `dev/apps` — **есть** (`KDaHLxbFtPAjYA`); осталось наполнить APK + `catalog.json` |
| 2 | Доступ разработчику DCL | Права на `apps/dcl-launcher/`; шаблон `version.json` — **с вашей стороны** |
| 3 | Публикация first-party MVP | Monitor (копия/ссылка), MQTT, camd, DCLInstall в `apps/` + catalog — CLI `tools/build_apps_catalog.py` + GUI `tools/appstore_manager/` (Windows) |
| 4 | Модуль `:store` | **сделано (MVP):** UI списка/карточки, download, verify, install Intent; самообновление `tbox-store` (баннер + карточка); unit-тесты парсера |
| 5 | Связка с Monitor | **сделано:** кнопка на вкладке OTA + `TboxStoreLauncher` / action `vad.dashing.store.action.OPEN` |
| 6 | Сторонние | Процесс рецензии + первая запись `third-party` в catalog (схема готова; DCL launcher как пример) |
| 7 | Зеркало Mail.ru | Share + клиентский fallback — **сделано** (`StoreCloudFacade`: Авто / Яндекс / Mail.ru). Контент в обе локальные папки пишет `tools/appstore_manager` (weblink `o49B/3BR5ZvGXA`) |
| 8 | Фаза 2 | voice, A10 oneshot, dexopt/root install, свертка OTA Monitor |

---

## 10. Открытые мелочи (не блокируют старт спеки)

- ~~Финальные `applicationId` / название на экране~~ — решено: **Dashing Store** / `vad.dashing.store` (id каталога `tbox-store`).
- ~~Отдельный public key vs подпапка OTA~~ — решено: **отдельный** AppStore share.
- Иконки: файл `apps/<id>/icon.png` (+ webp/jpg), в catalog поле `icon`;
  Store качает только явный `icon`, иначе иконка установленного пакета / буква.
- Формат иконки (PNG в папке приложения vs URL).
- Кто куратор `catalog.json` при одновременной публикации лаунчера разработчиком
  (merge вручную vs скрипт «собрать catalog из всех `apps/*/version.json` + overlay метаданных»).

---

## 11. Версии first-party приложений

Одно правило на каждое приложение. Общая подпись и имя APK — `gradle/apk-release.gradle`. Каталог — `tools/app_releases.py`, проверка — `python tools/check_app_versions.py` (с `--base origin/preRelease` ещё и рост `versionCode`; на PR её запускает workflow «App versions»).

| Приложение | Версия | Журнал | Имя APK |
|------------|--------|--------|---------|
| TBox Monitor | `app/build.gradle.kts` | [`Changelog.dm`](../Changelog.dm) | `tbox-monitor-<versionName>-<debug\|release>.apk` |
| Dashing Store | `store/build.gradle.kts` | [`store/Changelog.dm`](../store/Changelog.dm) | `store-<versionName>-<debug\|release>.apk` |
| Остальные Gradle-модули | `<модуль>/build.gradle.kts` | `<модуль>/Changelog.dm` | `<модуль>-<versionName>-<debug\|release>.apk` |
| Установка DCL | `tools/dcl_install/AndroidManifest.xml` | [`tools/dcl_install/Changelog.dm`](../tools/dcl_install/Changelog.dm) | `DclInstall.apk` (`build.ps1`) |

У Monitor и Store `versionName` в имени файла уже содержит суффикс `-ru` / `-en`. Префикс `tbox-` только у Monitor. Id карточки магазина по-прежнему `tbox-store` (это не имя APK).

Правила:

1. Перед публикацией на Диск: поднять **versionCode** (+1), обновить **versionName** (semver), дописать блок сверху в `Changelog.dm` этого приложения. `python tools/check_app_versions.py` должен пройти.
2. Собрать release: `python tools/build_app_release.py --module store --output-dir <папка вне репо>` (для Monitor и Store по умолчанию ru и en). В Windows-менеджере «Заменить APK…» для `tbox-store` оба flavor — Store на ГУ увидит обновление по `versionCode`.
3. Первый учтённый выпуск Store: **0.1.0** (`versionCode` 1). Уже выданные `versionCode` не перенумеровываются.

---

## 12. Критерий готовности MVP

На A9 и A10 (где применимо): магазин ставится один раз с USB, открывает
`apps/catalog.json` с канала release, ставит MQTT (или другое лёгкое
first-party) поверх, показывает статус «установлено», предлагает обновление
после поднятия `versionCode` на Диске. OTA Monitor и Store читают одну и ту же
карточку `tbox-monitor` на AppStore share.
