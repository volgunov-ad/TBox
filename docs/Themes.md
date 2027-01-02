# Темы: как это работает

Документ описывает вкладку **«Темы»** в левом меню, формат файла `.tboxtheme`, материализованный кэш на диске, **runtime-состояние** (`runtime.json`), глобальные настройки в DataStore и автоматическое переключение тем по **режиму вождения**.

Для разработчиков в конце — цепочки вызовов, классы и известные ограничения.

---

## Зачем нужны темы

Тема — это переносимый набор настроек оформления и раскладки интерфейса. Её можно:

- **сохранить** в файл `.tboxtheme` и передать на другое ГУ;
- **применить** из файла одним действием;
- **назначить** отдельному режиму вождения (ECO, SPORT и т.д.), чтобы оформление менялось автоматически при переключении режима на машине.

Темы **не заменяют** резервную копию JSON: это отдельный механизм с собственным форматом и кэшем на диске.

---

## Два независимых слоя «темы»

В приложении не смешивать два разных понятия:

| Слой | Что переключается | Откуда сигнал | Где хранится |
|------|-------------------|---------------|--------------|
| **Светлая/тёмная тема ГУ** | Палитра Material, какая папка обоев light/dark, цвета кнопок на главном экране | `ThemeObserver` в `BackgroundService` → `TboxRepository.currentTheme` (1 = light, 2 = dark) | DataStore: `follow_system_day_night` (по умолчанию вкл.) и `app_day_night_theme` при отвязке; в режиме слежения — только в памяти из Settings ГУ |
| **TBox theme bundle** (`.tboxtheme`) | Панели, плитки, обои, иконки, число страниц, позиции кнопок | Ручное применение, intent, `DriveModeThemeWatcher` по CAN | DataStore + `files/themes/{cacheKey}/` |

Переключение ECO/NOR/SPT — это **второй** слой. Переключение день/ночь на головном устройстве — **первый**; оно влияет на то, из какой подпапки `wallpaper/light` или `wallpaper/dark` читаются обои и какие цвета берутся из настроек темы.

Штатную тему день/ночь ГУ можно менять плиткой **«Тема день/ночь»** (см. [PANELS_AND_WIDGETS_RU.md](PANELS_AND_WIDGETS_RU.md)): нужны **изменение системных настроек** в Android и ADB `pm grant … WRITE_SECURE_SETTINGS`.

В **Настройки → Прочее** есть переключатель **«Следить за темой день/ночь (светлая/темная) системы»** (по умолчанию вкл.). Если его выключить, `ThemeObserver` перестаёт слушать Settings ГУ, а виджет меняет только тему приложения (`currentTheme`) — без ADB. Двойной тап по виджету в этом режиме снова включает слежение (с тостом).

### Ключи Settings: Android 9 vs Android 10

Выбор бэкенда ключей в TBM: режим ГУ `HeadUnitCanMode.Android10Vhal` (и/или `SDK_INT >= Q` как запасной признак). Код: `HeadUnitDayNightMapping`, `HeadUnitDayNightRepository`, `ThemeObserver`.

Спутниковые приложения `:camd`, `:mqtt`, `:store` читают те же ключи через модуль `:monitor-shared` (исходники в `shared/daynight/`) (`HeadUnitDayNightReader` + Compose `rememberIsHeadUnitDarkTheme`): только follow, без записи Settings и без переключателя «своя тема». Стек A9/A10 там определяется по наличию ключей (`getString != null`), с приоритетом Adayo и запасным `SDK_INT >= Q` — без `UniversalCanRepository`. `HeadUnitDayNightReader` при создании синхронно читает Settings и сразу кладёт нормализованную тему в `StateFlow` (immediate `start` на main тоже публикует in-place), чтобы первый Compose-кадр не мигал светлой палитрой на тёмном ГУ.

На A10 (часто API 28) `ThemeObserver` может стартовать раньше, чем `UniversalCanRepository.mode` станет `Android10Vhal`, и первый deliver читает A9 `DAY_NIGHT_STATUS` (дефолт light). После смены CAN mode и перед первым показом плавающих панелей вызывается `ThemeObserver.resyncFromHeadUnit()` (сброс `lastDeliveredTheme` + повторное чтение `adayo_skin`), чтобы прозрачные floating-плитки не оставались с «чёрным» текстом light-темы на тёмной шкуре ГУ.

> **Пометка:** «Android 10» в названии режима — линейка Adayo/VHAL. Штатный UI может показывать `Build.VERSION.RELEASE = 10`, тогда как API платформы у прошивки часто остаётся **28** (см. [CAN_BACKENDS_RU.md](CAN_BACKENDS_RU.md) §«Пометка про Android 10»).

| Роль | Android 9 (mbCAN) | Android 10 (Adayo / VHAL) |
|------|-------------------|---------------------|
| Ручной день | `Settings.Global` `com.mb.provider.night_mode_auto` = `0` | `auto_skin` = `0` + `adayo_skin` = `1` |
| Авто | `night_mode_auto` = `1` | `auto_skin` = `1` (+ broadcast `com.adayo.auto.theme`) |
| Ручная ночь | `night_mode_auto` = `2` | `auto_skin` = `0` + `adayo_skin` = `2` |
| Фактический light/dark | `Settings.System` `DAY_NIGHT_STATUS` (`1`/`2`) | `Settings.Global` `adayo_skin` (`1` day / `2` night) |

На A10 ручное переключение идёт штатным путём: `startService` `com.adayo.launcher.SET_THEME` (`package=com.adayo.launcher`, extra `skin`); при недоступности сервиса — fallback `Settings.Global.putInt(adayo_skin, …)`.

---

## Архитектура хранения состояния

У каждой материализованной темы три уровня данных:

```
┌─────────────────────────────────────────────────────────────────┐
│  DataStore (глобально, одно на всё приложение)                  │
│  • active_theme_uri          → cacheKey активной темы           │
│  • main_screen_wallpaper_*   → URI папок обоев light/dark       │
│  • main_screen_wallpaper_selection_by_page                      │
│  • main_screen_current_page, main_screen_page_count, panels…    │
│  • drive_mode_theme_paths    → { rawValue → URI .tboxtheme }    │
└─────────────────────────────────────────────────────────────────┘
         ▲ записывается при активации и при правках UI
         │ читается главным экраном напрямую
         ▼
┌─────────────────────────────────────────────────────────────────┐
│  files/themes/{cacheKey}/  (per-theme кэш на диске)            │
│  • manifest.json     — метаданные materialize                     │
│  • theme.json        — снимок при экспорте / первой распаковке   │
│  • runtime.json      — живое состояние темы (обои, страница)    │
│  • wallpaper/light|dark/, icons/, ui_icons/,                    │
│    tile_backgrounds/, panel_backgrounds/,                       │
│    screensaver_backgrounds/                                     │
└─────────────────────────────────────────────────────────────────┘
```

### `theme.json` vs `runtime.json`

| Файл | Когда создаётся | Когда меняется | Роль при активации |
|------|-----------------|----------------|-------------------|
| **`theme.json`** | Materialize (распаковка ZIP) | Повторный apply/sync того же ключа | Импорт панелей, цветов, pageCount; дефолтные обои, если нет runtime |
| **`runtime.json`** | Первый materialize (`seedFromThemeJsonIfMissing`) или первая запись UI | Свайп обоев, смена страницы (обычный и оконный режим), snapshot при смене темы | **Приоритет** над `theme.json` для обоев, `currentPage` и `currentPageWindowMode` |

**Важно:** существующий `runtime.json` при повторной materialize **не перезаписывается** целиком — только точечно через `ThemeRuntimeState.patch` (merge).

Схема `runtime.json`:

```json
{
  "wallpaperSelectionByPage": {
    "light": { "1": "wallpaper_a.jpg" },
    "dark":  { "1": "wallpaper_b.jpg" }
  },
  "currentPage": 1,
  "currentPageWindowMode": 2,
  "floatingScreens": {
    "floating-screen-1": { "currentPage": 2, "wallpaperSelectionByPage": { "light": { "2": "a.jpg" } } }
  }
}
```

- `currentPage` — страница главного экрана в обычном (fullscreen) режиме.
- `floatingScreens` — страница и обои каждого плавающего экрана. Пишется при snapshot уходящей темы и важнее `floatingScreens.runtime` из `theme.json`.
- `currentPageWindowMode` — дефолтная страница оконного режима для этой темы. Активация темы (в том числе по режиму движения) обновляет её в DataStore/runtime независимо от активного freeform.
- Явная `launcherFreeformOverlayPage` ярлыка — **временный pin сессии**, а не запись в `currentPageWindowMode`: пока companion запущен, overlay остаётся на выбранной странице даже при смене темы. Ручной свайп overlay снимает pin и сохраняет выбранную пользователем страницу как новый `currentPageWindowMode` активной темы. Прочерк запускает без pin.
---

## Где в интерфейсе

Вкладка **«Темы»** (`themes`) в левом меню — по умолчанию включена. Расположена после **«Настройки плавающих панелей»** и перед **«Настройки главного экрана»**.

На вкладке доступны:

| Элемент | Действие |
|---------|----------|
| **Создать тему** | Экспорт выбранных разделов в файл `.tboxtheme` |
| **Текущая тема** | Имя активной темы (из кэша) |
| **Применить тему** | Выбор файла `.tboxtheme` → материализация и активация |
| **Открыть из файлового менеджера** | Файл `.tboxtheme` через «Открыть с помощью» → диалог подтверждения |
| **Очистить папку тем** | Удаление кэшей, кроме текущей активной темы; сброс назначений по режимам |
| **Темы по режиму вождения** | Назначение файла темы на каждый режим |

---

## Файл `.tboxtheme`

Расширение: **`tboxtheme`**. По сути это ZIP-архив:

```
theme.json
assets/wallpaper/light/
assets/wallpaper/dark/
assets/floating_screen_wallpaper/{screenId}/light/
assets/floating_screen_wallpaper/{screenId}/dark/
assets/icons/
assets/ui_icons/
assets/tile_backgrounds/
assets/panel_backgrounds/
assets/screensaver_backgrounds/
```

### `theme.json`

| Поле | Значение |
|------|----------|
| `formatVersion` | `1` |
| `type` | `"tbox_theme"` |
| `exportedAtMillis` | время экспорта |
| `sections` | массив включённых разделов |
| `mainScreen` | настройки главного экрана (если раздел включён) |
| `floatingPanels` | плавающие панели |
| `floatingScreens` | плавающие экраны |
| `appIcons` | пакеты с кастомными иконками приложений и ключи иконок HTTP-запросов |

В `mainScreen` могут быть `wallpaperSelectionByPage` и `currentPage` — они попадают в `runtime.json` при первой materialize (seed), если файла runtime ещё нет.

### Разделы темы (`sections`)

#### 1. `mainScreen`

Страницы, визуальная тема (фон холста, угловые кнопки `cornerButtons`, обрезка обоев), позиции всех угловых кнопок (`settingsButton`, `addButton`, `pagePrevButton`, `pageNextButton`, `exitWindowModeButton` ×, `restoreWindowModeButton` □), **все панели главного экрана** с плитками, выбранные файлы обоев.

#### 2. `floatingPanels`

Все плавающие панели: сетка, размер, позиция, плитки.

#### 3. `appIcons`

PNG (или исходный XML `vector` / `shape` / `layer-list`, который при materialize растеризуется в PNG) для виджетов «Ярлык приложения» и «HTTP-запрос».

- Ярлыки приложений: `packages[]`, zip-папка `assets/icons/`, кэш `files/themes/{cacheKey}/icons/{packageName}`.
- HTTP-запросы: `httpRequestIconKeys[]`, zip-папка `assets/http_request_icons/`, кэш `files/themes/{cacheKey}/http_request_icons/{panelId}-{widgetIndex}`.

Иконки HTTP-запросов привязаны не к URL, а к конкретной плитке конкретной панели. Поэтому при экспорте темы собираются только ключи реально используемых виджетов «HTTP-запрос» из выбранных разделов `mainScreen`, `floatingPanels` и/или `floatingScreens`.

#### 4. `uiIcons`

Пользовательские иконки встроенных виджетов, левого меню и угловых кнопок главного экрана.
Идентификаторы стабильны и не зависят от числовых Android resource id. Файлы находятся в
`assets/ui_icons/{iconKey}`, после materialize — в `files/themes/{cacheKey}/ui_icons/{iconKey}`.
Допустимы растр и XML `vector` / `shape` / `layer-list` без ссылок `@`/`?`; XML при materialize
записывается как PNG. Числа вида `.3` принимаются; битые числа и обрезанный `pathData` отклоняются.
`android:tint` с hex-цветом и `android:autoMirrored` игнорируются. То же для варианта `{iconKey}.dark`.

Ключи угловых кнопок главного экрана: `main_screen.button.settings`, `main_screen.button.add`,
`main_screen.button.wallpaper.prev` / `.next`, `main_screen.button.window.exit` / `.restore`.

Для иконок с опцией «Не менять цвета» дополнительно может быть файл
`assets/ui_icons/{iconKey}.dark` (тёмная тема). Если загружен только один из day/night файлов,
он используется для обеих тем. В `theme.json` секция выглядит так:

```json
"uiIcons": {
  "keys": ["menu.tab.modem", "dashboard.vehicle.trunk"],
  "preserveColors": ["menu.tab.modem"]
}
```

`preserveColors` — список ключей, для которых приложение не подменяет цвет (день/ночь и
active/inactive). При активации темы флаги мержатся в DataStore для ключей из `keys`.

Область применения `uiIcons` независима от `appIcons`. Если она выключена, кэш темы не
участвует в чтении или записи UI-иконок: используются `files/ui_icons/`, затем встроенные
drawable/Material Icons. Дисковый кэш темы при этом не удаляется.

#### 5. `floatingScreens`

Пять [плавающих экранов](PANELS_AND_WIDGETS_RU.md#4-плавающие-экраны). Область применения — `ThemeApplyTarget.FLOATING_SCREENS`, в интерфейсе «Плавающие экраны». При создании темы галочка включена, если хотя бы один экран изменён.

```json
"floatingScreens": {
  "screens": [
    { "id": "floating-screen-1", "name": "", "enabled": true, "fullscreen": true,
      "x": 0, "y": 0, "width": 0, "height": 0, "backgroundMode": "wallpaper", "showClose": true,
      "settings": { "pageCount": 2, "wallpaperCrop": false, "cornerButtonSizeDp": 50 },
      "panels": [] }
  ],
  "runtime": { "floating-screen-1": { "currentPage": 2 } }
}
```

- Сохраняются имя, `enabled`, геометрия, вид фона, показ ×, страницы, обрезка обоев, цвета, вид и положение кнопок, панели в формате `mainScreen`. Текущая видимость не сохраняется.
- Не входят и при применении не меняются: шаг, привязка и показ сетки, разрешение правки панелей и экрана, открытие при запуске и его задержка.
- Обои лежат в `assets/floating_screen_wallpaper/{screenId}/light|dark/`. Принимаются только `floating-screen-1`…`floating-screen-5`. Фоны панелей и плиток и иконки идут в общие папки.
- Применение заменяет все пять экранов; отсутствующие сбрасываются. Тема без раздела их не трогает.
- Экран с неизвестным `id` отбрасывается с записью в журнал. Совпавший id панели заменяется, привязанные к нему файлы копируются под новый id.
- На время активации окна экранов закрыты. Возврат к прежней теме восстанавливает её экраны, страницы и обои.
- `formatVersion` остаётся `1`: старые версии пропускают неизвестный раздел.

### Иконки и фоны плиток (два уровня путей)

**Иконки приложений** — приоритет: кэш активной темы → `files/launcher_app_icons/` → системная.

**Иконки HTTP-запросов** — приоритет: кэш активной темы → `files/http_request_icons/`. Если файла нет или он не читается: при включённом заголовке плитка показывает только заголовок по центру на всю площадь; при выключенном заголовке рисуется `?`. С иконкой раскладка прежняя: заголовок сверху или снизу и картинка.

**Иконки виджетов и меню** — приоритет при включённой области `uiIcons`: кэш активной темы →
`files/ui_icons/` → встроенная иконка. При выключенной области кэш темы пропускается, а новые
изменения записываются в общую папку.

**Фоны плиток** — приоритет: `files/themes/{cacheKey}/tile_backgrounds/` → `files/tile_backgrounds/` → только цвет.

**Фоны панелей** (цвет / картинка / скругление всей панели) — JSON-поля в `panels[]`; картинки: `files/themes/{cacheKey}/panel_backgrounds/` → `files/panel_backgrounds/` → только цвет. Едут вместе с целями `mainScreenPanels` / `floatingPanels` (отдельного apply target нет).

**Фоны заставки** (`screensaverWidget`) — один слот (цвет или картинка, без light/dark) в JSON плитки; картинки: `files/themes/{cacheKey}/screensaver_backgrounds/` → `files/screensaver_backgrounds/` → только цвет. В `.tboxtheme` — `assets/screensaver_backgrounds/`; едут вместе с целями `mainScreenPanels` / `floatingPanels` (отдельного apply target нет). UI-decode overlay идёт через downsample (`decodeFileToOwnedImageBitmap`, как у фонов плиток/панелей). На вкладке «Темы» есть кнопка очистки shared `screensaver_backgrounds/` (как у tile_backgrounds / icons).

При активации темы файлы **не копируются** в общие папки — виджеты читают пути из кэша активной темы.

**Запись картинок при активной теме:** если в apply targets темы есть соответствующий раздел, новый выбор файла пишется **в кэш этой темы** (`wallpaper/`, `tile_backgrounds/`, `panel_backgrounds/`, `screensaver_backgrounds/`, `icons/`, `http_request_icons/`), а не в shared. Без активной темы (или без нужного target) — по-прежнему shared / внешняя папка обоев.

**Лимит размера картинок фона:** при выборе файла в UI и при распаковке темы длинная сторона не должна превышать **1920 px** (`UI_IMAGE_DECODE_MAX_EDGE_PX`). Более крупные файлы из чужой темы ужимаются при materialize / на старте приложения; декод в UI всегда идёт с downsampling — иначе полный кадр с телефона в плавающей панели может уронить ГУ по OOM.

---

## Materialize и Activate — два этапа

| Этап | Скорость | Что делает |
|------|----------|------------|
| **Materialize** | Медленно (IO, ZIP) | Распаковка в `files/themes/{cacheKey}/`, запись `theme.json`, `manifest.json`, assets; seed `runtime.json` если его ещё нет |
| **Activate** | Быстро | Импорт `theme.json` в DataStore, `applyActivationOverrides` из `runtime.json`, URI папок обоев, bump ревизий UI |

### Когда происходит materialize (распаковка ZIP)

| Триггер | Materialize | Activate |
|---------|-------------|----------|
| **«Выбрать файл»** для режима вождения (`assignDriveModeTheme`) | **Да** (при первом назначении; при повторном — sync) | Нет |
| **«Применить тему»** вручную (`ThemeApply.applyFromUri`) | **Да** (sync, если кэш уже есть) | Да |
| **Drive-mode watcher** при смене CAN | **Нет** | Да, только если кэш уже materialized |
| **Холодный старт приложения** | **Нет** | Только если watcher сработал по CAN |

**Контракт:** ZIP распаковывается при **выборе/применении файла**. При последующих запусках и при переключении режима на машине используется **готовый кэш**. Если папки `files/themes/drive_mode_*` нет (удалили вручную, импортировали backup без кэша), watcher **не** распаковывает архив сам — нужно снова **«Выбрать файл»** для режима на вкладке «Темы».

Повторное ручное применение того же `.tboxtheme` — это **sync-materialize**: `theme.json` и `manifest.json` обновляются; файлы с тем же именем в assets не перезаписываются; лишние в кэше удаляются.

---

## Цепочка активации темы

Все пути активации проходят через `ThemeActivationCoordinator.runWithThemeActivation` (process-wide mutex и флаг).

```mermaid
sequenceDiagram
    participant UI as MainScreen / Themes tab
    participant VM as SettingsViewModel
    participant Coord as ThemeActivationCoordinator
    participant SM as SettingsManager
    participant TM as ThemeMaterialization
    participant DS as DataStore
    participant RT as runtime.json

    Note over UI,RT: Перед сменой темы
    Coord->>VM: preThemeActivationFlush
    VM->>VM: flush pending wallpaper/page
    VM->>RT: snapshot outgoing theme cache

    Note over Coord,RT: Активация
    Coord->>Coord: themeActivationInProgress = true
    TM->>DS: saveActiveTheme(cacheKey)
    TM->>DS: importJson(theme.json)
    TM->>RT: applyActivationOverrides
  Note right of RT: обои из runtime.json,<br/>иначе theme.json,<br/>иначе пусто
    TM->>DS: wallpaper folder URIs
    Coord->>Coord: themeActivationInProgress = false
```

### Порядок в `activateFromCacheLocked`

1. `seedFromThemeJsonIfMissing` — создать `runtime.json` из `theme.json`, если файла нет.
2. `saveActiveTheme` — записать `active_theme_uri` (cache key) в DataStore.
3. `ThemeLayoutExport.importJson` — панели, pageCount, цвета, кнопки; при цели `MAIN_SCREEN_PANELS` также `currentPage` из `theme.json`.
4. **`ThemeRuntimeState.applyActivationOverrides`** — при включённой цели обоев перезаписать `main_screen_wallpaper_selection_by_page` в DataStore:
   - из `runtime.json`, если есть секция обоев;
   - иначе из `theme.json` `mainScreen.wallpaperSelectionByPage`;
   - иначе **пусто** (старые обои предыдущей темы в DataStore **не** сохраняются).
5. При наличии `currentPage` в `runtime.json` — переопределить страницу в DataStore.
6. `applyWallpaperDirsFromCache` — `file://…/wallpaper/light|dark`.
7. Обновить только ревизии областей, применённых темой или сменивших фактический источник
   (кэш темы ↔ общая папка). Области, не затронутые обеими темами, не инвалидируются.

### `ThemeActivationCoordinator`

Синглтон на весь процесс (важно: `SettingsManager` создаётся отдельно в `MainActivity` и `BackgroundService`, но координатор **общий**):

| Поле / метод | Назначение |
|--------------|------------|
| `themeActivationInProgressFlow` | UI не рисует file-backed обои/иконки/фоны во время смены темы |
| `preThemeActivationFlush` | Регистрируется в `SettingsViewModel.init`; сбрасывает pending-правки в outgoing `runtime.json` |
| `mainScreenWallpaperRevisionFlow` | Epoch для перезагрузки списка обоев (общий для UI и сервиса) |
| `markMainScreenUiReady` / `awaitMainScreenUiReady` | Watcher ждёт готовности UI перед первой активацией |

Пока `themeActivationInProgress == true`:

- `MainScreen` не рисует обои, очищает bitmap cache;
- виджеты: `suppressCustomIcon` / не рисуют фоны плиток;
- `scheduleSaveMainScreenWallpaperSelection` не принимает новые правки.

---

## Обои на главном экране: UI → DataStore → runtime.json

### Отображение

```
effectiveSelection = combine(
  DataStore.main_screen_wallpaper_selection_by_page,
  pendingWallpaperPatches   // оптимистичный overlay в ViewModel
)
```

Свайп обоев сразу меняет UI через pending; запись на диск — с debounce **500 ms**.

### Сохранение

1. `scheduleSaveMainScreenWallpaperSelection` — добавить patch, запустить debounce.
2. `flushMainScreenWallpaperSelectionInternal`:
   - собрать merged из DataStore + patches;
   - записать в DataStore;
   - `syncActiveThemeWallpaperSelectionReliable` → `runtime.json` (с одной повторной попыткой);
   - дождаться подтверждения из DataStore flow;
   - только then очистить pending (иначе мигание после свайпа).

### Когда вызывается flush

| Событие | Flush обоев и страницы |
|---------|------------------------|
| Debounce 500 ms после свайпа | Да |
| `Lifecycle.Event.ON_STOP` Activity (уход в фон) | Да |
| **`DisposableEffect.onDispose`** при уходе с вкладки главного экрана | Да |
| `preThemeActivationFlush` перед сменой темы | Да |
| Переход на вкладку консоли **без** dispose (не применимо — MainScreen снимается с дерева) | Через `onDispose` |

При уходе в консоль/настройки **внутри приложения** срабатывает `onDispose` у `MainScreen`, а не только `ON_STOP` Activity — это гарантирует запись даже если debounce не успел.

### Синхронизация в кэш при смене темы

Перед активацией **новой** темы `preThemeActivationFlush`:

1. Отменяет debounce-задачи.
2. Flush pending → DataStore + `runtime.json` **исходящей** темы.
3. `snapshotMainScreenRuntimeToThemeCache(outgoingCacheKey)` — явный ключ уходящей темы (не путать с уже записанным `active_theme_uri`).
4. `snapshotLiveLayoutToThemeCache(outgoingCacheKey)` — экспорт текущего layout из DataStore в `theme.json` уходящей темы и обновление fingerprint в `manifest.json`, чтобы ECO→NOR→ECO восстанавливал правки панелей/плиток, а не исходный снимок при materialize.

---

## Холодный старт приложения

```mermaid
sequenceDiagram
    participant Boot as Boot / MainActivity
    participant BS as BackgroundService
    participant Watcher as DriveModeThemeWatcher
    participant Val as ThemeSettingsValidator
    participant UI as MainScreen

    BS->>Watcher: start() сразу в onCreate
    BS->>Val: validateOnStartup (async)
    Boot->>UI: setContent, SettingsViewModel.init
    UI->>UI: markMainScreenUiReady
    Note over UI: UI рисует из DataStore прошлой сессии
    Watcher->>Watcher: awaitMainScreenUiReady
    Watcher->>Watcher: debounce CAN 2s
    alt кэш materialized
        Watcher->>Watcher: activateFromCache only
    else кэш отсутствует
        Watcher->>Watcher: пропуск (нужно заново выбрать файл)
    end
```

**На старте нет автоматической реактивации** сохранённой темы «для красоты» — главный экран показывает то, что уже в DataStore. Полная цепочка activate запускается при смене режима CAN (после UI ready) или при ручном применении.

`ThemeSettingsValidator` при старте (из сервиса и из `TboxApp`):

- сбрасывает `active_theme_uri`, если cache key есть, а папки кэша нет;
- удаляет недоступные URI из `drive_mode_theme_paths`;
- нормализует pageCount / currentPage / панели.

---

## Темы по режиму вождения

Для каждого режима (ECO, NOR, SPT, …) можно назначить отдельный `.tboxtheme`.

### Назначение файла

1. **«Темы»** → режим → **«Выбрать файл»**.
2. URI сохраняется в `drive_mode_theme_paths`.
3. **`materializeDriveModeThemeFromUri`** — распаковка в `drive_mode_{rawValue}_{slug}` (единственный штатный момент создания кэша для режима).

### Автопереключение (`DriveModeThemeWatcher`)

- CAN: `VEHICLE_DRIVEMODE`, fallback `VEHICLE_DRIVEMODE_6DCT_WET`.
- **Debounce 2 с** — тема применяется после стабилизации режима.
- Dedup: тот же `cacheKey` + `modeRawValue` не активируется повторно.
- Ждёт `awaitMainScreenUiReady()` перед активацией.
- **Только `activateFromCache`** — без распаковки ZIP.
- Активации сериализуются; UI видит `themeActivationInProgress` через координатор.

### Удаление назначения

**«Удалить»** у режима убирает URI; папка кэша остаётся до **«Очистить папку тем»**.

---

## Кэш на диске

```
files/themes/{cacheKey}/
  manifest.json
  theme.json
  runtime.json          ← per-theme живое состояние (может отсутствовать до первого seed)
  wallpaper/light/
  wallpaper/dark/
  floating_screen_wallpaper/{screenId}/light|dark/
  icons/
  ui_icons/
  tile_backgrounds/
  panel_backgrounds/
  screensaver_backgrounds/
```

### Ключ кэша (`cacheKey`)

| Источник | Формат | Пример |
|----------|--------|--------|
| Ручное применение | имя файла, санитизация, суффикс `_2` при коллизии | `MyTheme` |
| Режим вождения | `drive_mode_{rawValue}_{slug}` | `drive_mode_2_eco` |

В DataStore `active_theme_uri` хранит **cache key**, не URI zip. Исходный URI — в `manifest.json`.

---

## Создание и применение темы (кратко)

**Создать:** «Темы» → «Создать тему» → разделы → имя файла → «Загрузки».

**Применить:** «Применить тему» → SAF → materialize + activate.

**Открыть из файлового менеджера:** intent → диалог подтверждения → тот же путь.

---

## Очистить папку тем

1. Удаляет все `files/themes/*`, **кроме** кэша текущей активной темы.
2. Сбрасывает `drive_mode_theme_paths`.

Уже применённые настройки интерфейса в DataStore **не откатываются**.

---

## Связь с резервной копией JSON

| Что | JSON backup | `.tboxtheme` | Кэш `files/themes/` |
|-----|-------------|--------------|---------------------|
| Раскладка панелей | да | да | `theme.json` |
| `active_theme_uri` | да | — | — |
| `drive_mode_theme_paths` | да | — | — |
| Обои (файлы) | нет | да | да |
| Иконки / фоны плиток | нет (только файлы на диске) | да | да |
| **`runtime.json`** (текущий выбор обоев/страница per-theme) | **нет** | seed из `theme.json` при первом materialize | да |

После импорта backup на новое ГУ: назначить/применить `.tboxtheme` заново или выбрать файлы по режимам — кэш и `runtime.json` в backup **не** переносятся.

---

## Типовые сценарии

### Перенос на другое ГУ

Создать `.tboxtheme` → скопировать → «Применить тему».

### Несколько тем под режимы

Назначить файл каждому режиму → при вождении CAN переключает activate из кэша.

### Обновить тему из изменённого файла

Повторно применить `.tboxtheme` с тем же ключом — sync-materialize.

### Свайп обоев в одном режиме

Выбор пишется в DataStore и `runtime.json` активной темы; при смене ECO→NOR→ECO для ECO восстановится последний выбор из `runtime.json` этой темы.

### Правки при активной теме режима

Картинки (обои, фоны плиток/панелей, иконки) при наличии нужного apply target пишутся в `files/themes/{cacheKey}/…`. Перед сменой режима (в т.ч. CAN) layout из DataStore сохраняется в `theme.json` уходящей темы — после возврата на режим правки не откатываются к первому materialize.

---

## Техническая справка (для разработчиков)

### Основные классы

| Класс | Назначение |
|-------|------------|
| `ThemeActivationCoordinator` | Process-wide: mutex активации, `themeActivationInProgress`, flush-hook, UI-ready gate, wallpaper epoch |
| `ThemeMaterialization` | Materialize, `activateFromCacheLocked`, sync в `runtime.json` |
| `ThemeRuntimeState` | Чтение/запись/patch `runtime.json`, `applyActivationOverrides`, seed |
| `ThemeLayoutExport` | `importJson` / `exportJson` для `theme.json` |
| `FloatingScreenTheme` | Раздел `floatingScreens` и обои плавающих экранов |
| `ThemeApply` | `applyFromUri`, `materializeDriveModeThemeFromUri`, `activateFromCache` |
| `DriveModeThemeWatcher` | CAN → activate из кэша |
| `ThemeSettingsValidator` | Санация при старте |
| `SettingsViewModel` | Pending patches обоев, debounce, `preThemeActivationFlushHook` |
| `SettingsManager` | DataStore; делегирует активацию координатору |
| `ThemesTabContent` | UI вкладки «Темы» |

### Ключи DataStore (темы и главный экран)

| Ключ | Содержимое |
|------|------------|
| `active_theme_uri` | cache key активной темы |
| `active_theme_fingerprint` | SHA-256 `theme.json` |
| `active_theme_sections` | JSON-массив разделов |
| `drive_mode_theme_paths` | `{ "rawValue": "sourceUri" }` |
| `main_screen_wallpaper_light_folder_uri` | `file://…/wallpaper/light` |
| `main_screen_wallpaper_dark_folder_uri` | `file://…/wallpaper/dark` |
| `main_screen_wallpaper_selection_by_page` | JSON: выбор файла обоев per page / light|dark |
| `main_screen_current_page` | Текущая страница (1-based) |
| `floating_screens` | JSON пяти плавающих экранов |
| `floating_screens_runtime` | Страница и обои плавающих экранов |

Ревизия обоев `mainScreenWallpaperRevisionFlow` — **в памяти** (координатор), не в DataStore; bump при смене папок/активации.

### Точки входа активации

| Вызов | Откуда |
|-------|--------|
| `ThemeApply.applyFromUri` / `applyBytes` | Вкладка «Темы», intent |
| `ThemeMaterialization.activateFromCache` | Явная реактивация |
| `materializeAndActivateDriveModeFromCache` | `DriveModeThemeWatcher` (только activate, без ZIP) |
| `materializeAndActivateFromCache` | Ручной apply (materialize + activate) |

### Тесты

| Файл | Что проверяет |
|------|----------------|
| `ThemeCacheKeysTest` | Формат ключей, `drive_mode_*` |
| `ThemeRuntimeStateTest` | Seed, `resolveWallpaperSelectionsForActivation` |
| `MainScreenWallpaperSelectionsMergeTest` | `applyPendingWallpaperPatches` |
| `ThemeActivationCoordinatorTest` | UI-ready, начальное состояние флага |
| `DriveModeThemeKeyTest` | Резолв режима CAN → cache key |
| `FloatingScreenThemeTest` | Раздел `floatingScreens`, совместимость, возврат к прежней теме |

### Известные ограничения / возможные доработки

- **Импорт JSON backup** с `drive_mode_theme_paths` без кэша: watcher не materialize — нужно вручную «Выбрать файл» (можно добавить materialize при импорте).
- **`ThemeSettingsValidator`** и активация не под одним mutex — теоретическая гонка `clearActiveTheme` vs activate.
- **Debug-панель** `runtime.json` на вкладке «Темы» закомментирована в коде; можно включить для диагностики рассинхрона DataStore/runtime.
- **Фоны плиток/панелей в `.tboxtheme`:** при materialize и на старте (`ThemeSettingsValidator`) картинки с ребром > [UI_IMAGE_DECODE_MAX_EDGE_PX] (1920) ужимаются на диске; UI декодирует с `inSampleSize`. Иначе полный JPEG с телефона (например 2160×3840) в enabled-плавающей панели даёт OOM и перезагрузку ГУ (A10). При применении через SAF лимит того же размера.
- **Повторный sync-materialize** из исходного `.tboxtheme`: файлы с тем же именем в assets не перезаписываются; live-правки в кэше (другие имена обоев, изменённый `theme.json`) остаются, пока кэш не очистят.

---

## См. также

- [SYSTEM_COLORS_PLAN_RU.md](SYSTEM_COLORS_PLAN_RU.md) — план палитры интерфейса и слота темы (не реализовано);
- [USER_GUIDE_RU.md](USER_GUIDE_RU.md) — пошаговая работа с интерфейсом;
- [TBOX_PROXY_RU.md](TBOX_PROXY_RU.md) — обмен с TBox;
- [PANELS_AND_WIDGETS_RU.md](PANELS_AND_WIDGETS_RU.md) — плитки в темах;
- [Trips.md](Trips.md) — виджеты поездки в конфиге плиток темы.
