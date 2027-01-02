# Режим «Работа в среде лаунчера DCL»

Кратко для разработчиков и ручной проверки на ГУ. Контракт API: [DCL_LAUNCHER_API_FOR_VENDOR_RU.md](DCL_LAUNCHER_API_FOR_VENDOR_RU.md), клиент: `vad.dashing.tbox.dcl.*`.

## Два независимых ключа (+ Main-only mode)

| Preference | Default | Владеет |
|------------|---------|---------|
| `vad.dashing.tbox.dcl_launcher_environment_enabled` | **false** | сторонние ярлыки, App List, music open, automation `LaunchApplication` |
| `vad.dashing.tbox.launch_main_in_stock_app_window` | **true** | Main при **env OFF**: DCL `app_area` → Adayo stock (A10) → fullscreen |
| `vad.dashing.tbox.launch_main_dcl_mode` | migrate | Main при **env ON**: `fullscreen` / `full_width` / `app_area` (**только Main**, не дефолты ярлыков) |

**Миграция:** если `launch_main_dcl_mode` отсутствует — `launch_main_in_stock_app_window` true → `app_area`, false → `fullscreen`.

Settings: блок типа ГУ / лаунчер. First-run `VehicleFeatureSetupDialog` показывает только DCL-env (default OFF). Если пакет `ras.dashing.tbox.launcher` не установлен, переключатель среды **заблокирован**, рядом текст «Лаунчер DCL не установлен». Наличие пакета перечитывается при `ON_RESUME` и по `PACKAGE_ADDED` / `PACKAGE_REMOVED` / `PACKAGE_REPLACED` этого пакета, поэтому после установки DCL переключатель разблокируется без пересоздания экрана. Preference при этом **не** сбрасывается: уже включённая среда продолжает runtime fallback (обычный запуск). Блокировка не связана с окном Adayo. При env ON вместо boolean Main — трёхпозиционный выбор («полный экран» / «полный экран с барами (по ширине)» / «окно приложений»). A10 boolean «Запуск в окне приложений» **не меняется** при env OFF. A9 без DCL / env OFF — прежнее поведение (без picker).

## v1 — маршрутизация при env ON

| Путь | Поведение |
|------|-----------|
| Ярлык «Обычный» (`fullscreen`) | DCL `launchApp(..., mode=app_area)` |
| Ярлык «На всю ширину (DCL)» (`dcl_full_width`) | DCL `mode=full_width` (бары да, ADAS нет, не immersive) |
| Ярлык «На весь экран (DCL)» (`dcl_fullscreen`) | DCL `mode=fullscreen` |
| App List Open | только DCL `app_area` (кнопка stock-window скрыта) |
| Automation `LaunchApplication` | parity с ярлыком |
| Freeform / VD / stock | UI disable для **нового** выбора; сохранённые конфиги работают |
| API Unavailable / missing capability / `unsupported`/`internal` | raw `startActivity` + toast/journal; toggle **не** сбрасывается |
| DCL process dead / package missing (conservative process-list check) | skip Binder → same raw `startActivity`; clear cached caps/`available` so next launch does not wait on a hung provider |
| Binder `DeadObjectException` / any provider exception | treated as Unavailable → raw fallback (IntentHelper / ярлыки); Main **не** делает self-redirect |
| `busy` / `not_installed` / target errors | toast only (no raw fallback) |
| Main `app_area` | DCL `app_area` → иначе Adayo stock → иначе fullscreen |
| Main `full_width` | DCL `full_width` → иначе `app_area` → Adayo → fullscreen |
| Main `fullscreen` | DCL `fullscreen` если capability есть, иначе raw fullscreen |

**Main не переоткрывает себя через DCL:** `MainActivity` **не** вызывает DCL `launchApp` из `onCreate` / `onNewIntent`. Dock / лаунчер сами выбирают layout (в т.ч. `DEFAULT_FULL_WIDTH_PACKAGES` → `FULL_WIDTH`). Настройка Main DCL mode применяется **только** через `MainActivityIntentHelper` (виджеты, boot/автозапуск, broadcast «показать Main», открытие плитки floating). Автоматизации `LaunchApplication` для **сторонних** пакетов — через env routing; keep-split `ignored`/`already_in_split` по-прежнему на стороне DCL.

**A10 Adayo — отдельно:** при **выключенной** среде DCL внешний старт Main на display 0 (ярлык, ADB), в том числе повторный тап при уже открытом полноэкранном Main, может уйти в штатное окно Adayo `LAUNCH_APP`, если включена опция «в области приложений». При **включённой** среде DCL этот перенос не выполняется.

**Не путать** с режимом дилера в `tools/dcl_install` (hide DCL / unhide `wt.launcher3` + SystemUI): env-toggle в Monitor только меняет маршрутизацию launch, не прячет лаунчер.

Bulk-convert в Settings: freeform/VD/stock на ярлыках (legacy dashboard + main panels + floating) и в `LaunchApplication` → «Обычный». Не трогает Main, App List, уже-Обычный / DCL full_width / DCL fullscreen.

**Capability `launchFullWidth`:** если ключ есть в `getCapabilities` — гейт как у `launchAppArea` / `launchFullscreen` (явный `false` → raw fallback без Binder). Если ключа нет (gist v1.3 пока без caps) — всё равно вызываем `launchApp(mode=full_width)`; `unsupported` / `internal` / Unavailable → raw fallback, как у остальных режимов.

Код: `DclLauncherEnvironmentRouting`, `DclAppLaunchHelper`, `DashboardAppNavigation`, `MainActivityIntentHelper`, `LaunchMainInStockAppWindowDecision`, `MainDclLaunchMode`, `AutomationActionExecutor`.

## v2 — сигналы автоматизаций

| Signal | Тип | Источник |
|--------|-----|----------|
| `dcl_adas_panel_visible` | STATE on/off | `uiState.adasPanelVisible` |
| `dcl_top_bar_visible` | STATE on/off | `topBarVisible` |
| `dcl_bottom_bar_visible` | STATE on/off | `bottomBarVisible` |
| `dcl_notification_shade_expanded` | STATE on/off | `notificationShadeExpanded` |
| `dcl_overlay_open` | STATE on/off | `overlayOpen` (настройки DCL / Vehicle Settings); нет ключа / нет снимка → Unavailable (не off) |
| `dcl_screen_mode` | STATE home/single/full_width/fullscreen/split | `screenMode` |
| `dcl_left_package` | STATE package | `leftPackage` (split; пустой → нет значения) |
| `dcl_right_package` | STATE package | `rightPackage` (split; пустой → нет значения) |
| `dcl_foreground_package` | STATE package | `foregroundPackage` (источник DCL; не UsageStats `foreground_app`) |
| `dcl_smart_acc_active` | STATE on/off | `smartAccActive` (Smart ACC) |
| `dcl_smart_acc_config_enabled` | STATE on/off | `smartAccConfigEnabled` |
| `dcl_smart_acc_cruise_state` | STATE Off/Standby/Active/Override/Fault | `cruiseState` (не CAN `acc_cruise_state`) |
| `dcl_effective_speed_limit` | NUMBER км/ч | `effectiveSpeedLimit` |
| `dcl_smart_acc_speed_offset` | NUMBER км/ч | `adasAccSpeedOffset` |
| `dcl_smart_acc_target_speed` | NUMBER км/ч | `targetSpeed` |

Через существующие `state_equals` / `state`. Пока снимка DCL нет — `Unavailable`.

Действия: `dcl_set_smart_acc`, `dcl_toggle_smart_acc` → Binder `setSmartAcc` / `toggleSmartAcc`.

## Вне scope (v3)

Геометрия панелей / insets / auto-geometry freeform относительно `appAreaBounds`.
