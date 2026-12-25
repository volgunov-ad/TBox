# Панели и виджеты (плитки)

Документ описывает три поверхности отображения **плиток** (виджетов) в TBox Monitor (**1.1.0**), общую модель данных и **как добавить новый виджет** в код.

Пользовательские шаги настройки — в [USER_GUIDE_RU.md](USER_GUIDE_RU.md) (главный экран, плавающие панели, вкладка «Плитки»). Права для дня/ночи и регулировки зеркал — ниже в этом документе. Экспорт панелей в темы — в [Themes.md](Themes.md).

Актуальное для 1.1.0: HVAC (вентилятор, температуры, обдув, SYNC), багажник, складывание/регулировка зеркал, тема день/ночь, **яркость экрана ГУ / приборной панели / HUD** (`huScreenBrightnessWidget*`, `icmBrightnessWidget*`, `hudBrightnessWidget*`: stepper 1…10, центр — автояркость), **положение шторки и люка** (`sunshadePositionWidget*` / `sunroofPositionWidget*`: stepper 0…100 % шаг 10 %, центр — полное закрытие, если открыто или люк откинут, и полное открытие с 0 %; люк без откидывания), **выбор страницы главного экрана** (`mainScreenPageSelectorWidgetHorizontal` / `…Vertical`: 1…N кнопок по `pageCount`; в оконном режиме пишет `currentPageWindowMode` и снимает session pin), SLA/знак ограничения скорости, **ограничения скорости по картам, камеры и радары** (`osmSpeedLimitWidget`: текущий лимит OSM / последний радар, камера впереди по пути, следующий лимит по пути или камере; колонки настраиваются), **круиз-контроль (ACC и обычный CCS)**, stepper (громкость и HVAC), настраиваемый вид плитки (выравнивание, вес шрифта, положение заголовка, зазор сетки, отступы содержимого), шаг сетки панелей, описания типов в редакторе плитки; давление/температура шин через TBox или mbCAN/VHAL; **загрузка CPU и свободная ОЗУ** головного устройства (`cpuUsage`, `freeRamPercent`); **температуры ГУ** (`huSocTemperature` — SoC: зона `aoss-usr` на Android 9 / `cls0` на Android 10, `huCpuTemperature` — самая горячая CPU-зона `cpuss-*`/`cpu-1-*`, только Android 9, `huGpuTemperature` — зона `gpu-usr`, только Android 9; читаются из `/sys/class/thermal/thermal_zone*/temp`, миллиградусы → °C, недоступные зоны — прочерк); **газ/тормоз** (`gasBrakeWidget`: % педали газа с ГУ; красный текст при нажатом тормозе); **обслуживание дворников** (`wiperMaintenanceWidget`: тап — сервис On/Off; иконка Off / INT / Low / High по `WiperSts`); **средний расход топлива** (`averageFuelConsumption`: источник на вкладке «Поведение» — mbCAN/VHAL / текущая поездка / суточная поездка); **литры топлива** (`fuelLevelLiters` / `fuelLevelLitersActual` / литровая часть `fuelLevelWidget`: на вкладке «Поведение» — остаток или до полного бака); **параметр поездки** (`tripMetricWidget`: один показатель текущей или суточной поездки).

Встроенные drawable-иконки виджетов можно заменить глобально через **Настройки → Настроить
иконки виджетов и меню**. Для динамических виджетов каждое состояние (например, режим обдува,
уровень сети или положение дворников) имеет отдельную запись с описанием. Путь к файлу не входит
в `FloatingDashboardWidgetConfig`: используется стабильный семантический ключ и sidecar-файл.
Иконки могут входить в тему через независимую область `uiIcons`; подробности — в
[Themes.md](Themes.md).

Угловые кнопки главного экрана (шестерёнка настроек, «+» добавления панели, стрелки обоев,
крестик и квадрат оконного режима) тоже в `UiIconCatalog` (`main_screen.button.*`, категория
MAIN_SCREEN) и подменяются там же / через `uiIcons`.

---

## Три типа панелей

Все панели используют **одну модель плитки** (`FloatingDashboardWidgetConfig` + `DashboardWidget`) и **один рендерер** (`DashboardWidgetRenderer`). Отличаются размещение, хранение и режим редактирования.

| Поверхность | Пункт меню / экран | Класс UI | Ключ настроек |
|-------------|-------------------|----------|---------------|
| **Вкладка «Плитки»** | Левое меню → «Плитки» | `MainDashboardTab` | `dashboard_widgets`, `dashboard_rows`, `dashboard_cols` |
| **Панели главного экрана** | «Главная» | `MainScreenDashboardPanel` | `main_screen_dashboards` |
| **Плавающие панели** | Окна поверх приложений | `FloatingDashboard` + `FloatingOverlayController` | `floating_dashboards` |

«Меню плиток» в смысле **выбора типа данных** — это вкладка **«Тип»** полноэкранного редактора (`TileTypeTab` в `ui/WidgetEditorTileTabs.kt`): сетка карточек из `WidgetsRepository.getAvailableDataKeysWidgets()`, сгруппированная по разделам (`WidgetTypeSections` / `WidgetTypeSectionId`: Телеметрия, Поездки, Геопозиция и сеть, Климат, Шасси, Кузов, Аудио, Система, ESP32). Разделы выбираются в левой колонке (плюс «Недавние» и «На этой панели»); непустой поиск ищет по всем типам. Сверху — текущий тип, «Было: …» с возвратом и очистка плитки.

```mermaid
flowchart TB
  subgraph shared["Общий слой"]
    WR["WidgetsRepository — каталог dataKey"]
    WCC["WidgetConfigCodec — JSON"]
    DWR["DashboardWidgetRenderer"]
    TDP["TboxDataProvider — StateFlow по ключу"]
  end

  subgraph tab["Вкладка Плитки"]
    MDT["MainDashboardTab"]
  end

  subgraph main["Главный экран"]
    MSP["MainScreenPagePanels → MainScreenDashboardPanel"]
  end

  subgraph float["Плавающие окна"]
    FOC["FloatingOverlayController"]
    FD["FloatingDashboard"]
  end

  MDT --> DWR
  MSP --> DWR
  FD --> DWR
  DWR --> TDP
  WR --> MDT
  WR --> MSP
  WR --> FD
```

---

## 1. Вкладка «Плитки» (Main Dashboard Tab)

**Назначение:** полноэкранная сетка плиток внутри приложения (пункт меню «Плитки»).

### Поведение

- Сетка: собственный цикл `Row`/`Column` в `MainDashboardTab` (отступ 8 dp).
- **Долгое нажатие** на ячейку сразу открывает диалог выбора виджета (отдельного «режима редактирования» нет).
- **Короткое нажатие** — действие виджета (запуск приложения, режим вождения, переключатели кузова и климата и т.д.). Действие по типу плитки общее для вкладки «Плитки», главного экрана и плавающих панелей: `performDashboardTileClick` в `ui/DashboardTileClickActions.kt`.
- Опционально **графики** на плитках (`dashboardChart` в настройках).
- Хранение: `List<FloatingDashboardWidgetConfig>` в `dashboard_widgets`; размер сетки — `dashboard_rows` / `dashboard_cols`.

### Настройка (UI)

**Настройки** → блок **«Настройки экрана Плитки»** → строки/столбцы → меню **«Плитки»** → долгое нажатие на ячейку.

Привязка физической кнопки к плитке (**Shelly Blu / руль A9 / ESP-вход**) на вкладке «Поведение» для вкладки «Плитки» **не используется** — только главный экран и плавающие панели (см. ниже).

---

## 2. Панели главного экрана

**Назначение:** одна или несколько панелей поверх **обоев** на вкладке «Главная».

### Поведение

- Каждая панель — `MainScreenPanelConfig`: **относительные** координаты и размер (`relX`, `relY`, `relWidth`, `relHeight`), привязка к **странице** (`pageNumber`), зазор сетки плиток (`gridSpacingDp`), фон всей панели (`panelBackgroundColorLight/Dark`, `panelBackgroundImageRelPathLight/Dark`, `panelShape`).
- При `pageCount` > 1 свайп страниц **зациклен** (после последней — первая и наоборот), тем же приёмом, что у обоев: `HorizontalPager` с дубликатами краёв (`mainScreenPagePagerPageCount`). Кнопки выбора страницы и автоматизации по-прежнему переключают на конкретный номер без «перепрыгивания через край».
- Общая сетка: `DashboardPanelGridAndFrames`.
- **Долгое нажатие** по панели — режим редактирования (перетаскивание, изменение размера за угол; позиция/размер привязываются к **глобальному** `mainScreenPanelsLayoutSnapDp`, 1–50 dp, по умолчанию 1). Минимальный размер панели при resize — **2%** ширины/высоты экрана (ранее 3%). Глобальный переключатель `mainScreenPanelsLiveEditEnabled` («Редактирование панелей включено», вкладка **«Общие»**, по умолчанию вкл., в темы не входит): если выключен, долгое нажатие режим не открывает, панели остаются на месте, а уже открытый режим закрывается. Редактор в настройках (добавить панель, плитки, размер) не блокируется. Ключ пишется в JSON-резервную копию DataStore.
- **Короткое нажатие** на ячейку в режиме редактирования — полноэкранный редактор плитки.
- Уровень редактора **«Вся панель»**: имя, размер и положение на экране, строки/столбцы (**1…15**), расстояние между плитками, страница, действие по клику, индикатор отключения TBox.
- Режим редактирования автоматически выключается через **5 минут**.

### Настройка (UI)

**Настройки главного экрана** → **«Панели главного экрана»** → добавить панель → **«Главная»** → долгое нажатие для редактирования. В разделе настроек панелей: расстояние между плитками (на выбранную панель) и **общий** шаг сетки для всех панелей ГЭ (не входит в темы).

---

## 3. Плавающие панели (overlay)

**Назначение:** системные окна `TYPE_APPLICATION_OVERLAY` поверх любых приложений.

### Поведение

- Управление: `FloatingOverlayController` в `BackgroundService` синхронизирует список `floating_dashboards` с `WindowManager`.
- Окно: `FLAG_NOT_FOCUSABLE`; контент — Compose в `FloatingDashboardUI`.
- Позиция и размер в **пикселях** (`startX`, `startY`, `width`, `height`); минимум **25 px** при resize (ранее 50 px); **глобальный** `floatingPanelsLayoutSnapDp` — шаг привязки при drag/resize всех плавающих панелей в режиме редактирования (ручной ввод px в настройках не снапится; в темы не входит).
- **Глобальный** переключатель `floatingPanelsAllowBeyondScreen` («Перемещать за пределы экрана», по умолчанию выкл.): при включении панели в режиме редактирования не прижимаются к левому/верхнему краю и могут уходить за края экрана (`FLAG_LAYOUT_NO_LIMITS`); в темы не входит. При выключении следующие sync/drag/save снова прижимают origin к `≥ 0`.
- **Глобальный** переключатель `floatingPanelsAboveSystemBars` («Панели поверх штатных баров», по умолчанию выкл., в темы не входит). Штатные бары ГУ — окна SystemUI `STATUS_BAR` (A10: верх 0–90 px, слой 17) и `NAVIGATION_BAR` (`CarNavigationBar`, низ 960–1080 px, слой 23); `TYPE_APPLICATION_OVERLAY` (слой 12) под ними — панель видна сквозь прозрачные части бара, но касания получает бар. При включении TBox добавляет `OverlayAccessibilityService` в `Settings.Secure.enabled_accessibility_services` (не затирая чужие службы; нужно `WRITE_SECURE_SETTINGS`, при отсутствии — автовыдача через localhost ADB) и `FloatingOverlayController` переносит смонтированные панели в `TYPE_ACCESSIBILITY_OVERLAY` (слой 30, выше обоих баров и IME) без пересоздания Compose. Служба не подписана на события и не читает содержимое окон. Если служба не подключена — fallback на `TYPE_APPLICATION_OVERLAY`. При старте `BackgroundService` с включённой опцией служба включается повторно. Та же служба выполняет системные Back/Home для плиток `androidNavBackWidget` / `androidNavHomeWidget` (раздел ниже). Окно MainScreen window-mode не затрагивается.
- **Глобальная** задержка `floating_panels_show_on_service_start_delay_seconds` («Задержка показа плавающих панелей», **0–60 с**, по умолчанию **3**): тихий период после старта службы до **любого** первого показа плавающих панелей. Gate ставится в startup pipeline **до** Usage Stats / settings sync; блокирует и `syncFloatingDashboards`, и `ensureFloatingDashboards` (открытие новых окон). Hide/close не гейтятся. После открытия gate `startPeriodicJob` делает backup-`ensure` (коллектор настроек `.drop(1)` пропускает начальное значение). Не путать с settle force-show Usage Stats (~3 с после `Running` — действует только когда gate уже открыт) и с задержкой автозапуска Main (отдельная настройка, по умолчанию 2 с).
- **Долгое нажатие** — режим редактирования (drag + resize). Глобальный переключатель `floatingPanelsLiveEditEnabled` («Редактирование панелей включено», вкладка **«Общие»**, по умолчанию вкл., в темы не входит): если выключен, долгое нажатие режим не открывает и уже открытый режим закрывается. Редактор в настройках не блокируется. Ключ пишется в JSON-резервную копию DataStore. Независим от такого же переключателя главного экрана.
- **Короткое нажатие** на ячейку в edit mode открывает диалог в **главном окне** `MainActivity` (overlay не может показать фокусируемый диалог).
- Видимость: флаг `enabled`, правила скрытия/показа по foreground-приложению (Usage Stats: опрос **1 с**, окно событий **10 с**, без fallback `queryUsageStats`; смена fg принимается после 2 одинаковых опросов подряд ≈ **2 с**; пустой тик держит последний пакет; **смена MainActivity resume/pause пересчитывается сразу**; тот же сэмплер кормит автоматизацию «Приложение на экране»; sync без reorder/fade и без немедленного ensure). **Скрытие (sticky-hide):** пока приложение из списка скрытия считается открытым на экране, панели остаются скрытыми даже если UsageStats сообщает другой last-resumed пакет (два виртуальных дисплея). Sticky сбрасывается при background/pause отслеживаемого пакета, при смене на другой пакет из списка скрытия, при пропадании OEM AVM (`avm_state`), либо по safety TTL **60 с** без повторного resume. **Принудительный показ** по-прежнему только по focused/last-resumed пакету. Пока открыто главное окно TBox Monitor: force-show не монтирует панели; если в списке скрытия указан пакет самого TBox — панели из списка скрытия закрываются сразу, даже если sticky UsageStats ещё держит карты/навигацию. Force-show также отложен до завершения старта службы + ~3 с (и пока идёт boot-open главного экрана). Временное скрытие виджетом «Скрыть плавающие панели» (при скрытии sync без z-order remount; при повторном показе — с восстановлением порядка среди пересекающихся панелей). Z-order при обычном sync и при включении виджетом «Отключение плавающих панелей»: только реально показанные панели и только внутри геометрически пересекающихся групп.
- Порядок наложения — в **«Настройки плавающих панелей»** → «Порядок панелей».

### Настройка (UI)

**Настройки плавающих панелей** → добавить → разрешить «Поверх других окон» → задать размер в px, строки/столбцы (**1…15**), расстояние между плитками (на выбранную панель), **общий** шаг сетки для всех плавающих панелей, опционально «Перемещать за пределы экрана», при необходимости — **задержку первого показа** после старта службы (0–60 с, по умолчанию 3).

---

## Модель данных плитки

### Runtime (`DashboardWidget`)

Заголовок, единица, цвета, `dataKey` — для отрисовки.

### Persistence (`FloatingDashboardWidgetConfig`)

Сохраняется в JSON (общий для всех трёх типов панелей):

- `dataKey`, `showTitle`, `titleScale`, `iconScale`, `textScale`, `shape`, цвета light/dark текста и фона плитки
- цвета элементов управления (опционально; `null` = дефолт виджета): `controlInactiveColorLight/Dark`, `controlActiveColorLight/Dark`, `controlInactiveBackgroundColorLight/Dark`, `controlActiveBackgroundColorLight/Dark`
- скругление контролов: `controlShape` (`null` = дефолт класса: music/stepper → 10, остальные → 0)
- внешний отступ контролов: `controlPadding` (`null` = дефолт типа: музыкальные кнопки → 0, stepper/панель обдува → 6, остальные контролы → 4; 0–50 dp). Не путать с отступами ячейки. Промежутки между кнопками не входят в эту настройку.
- отступы контента от краёв ячейки: `paddingTopPercent` / `paddingBottomPercent` / `paddingStartPercent` / `paddingEndPercent` (0–50 %, по умолчанию 0)
- `mediaPlayers` (музыка), `mediaFollowPlayback` (все music-виджеты: автопереключение на плеер из списка, который сейчас играет; приоритет — последний ставший playing; пауза не откатывает выбор; после ручного свайпа suppress 15 с; по умолчанию выкл.), `mediaShowLikeButton` (все music-виджеты: кнопка «сердце»; MediaSession `Rating.RATING_HEART`; тумблер пустое/заполненное; скрыта, если плеер не поддерживает; по умолчанию выкл.; в обычном/cover — после Next, в `musicSquareWidget` — в верхнем ряду после play), `mediaShowAlbumArt` / `mediaAlbumArtColumnWidthPercent` / `mediaAlbumArtSide` (`musicWidget`: обложка слева или справа, 20–80 %, по умолчанию выкл. / 30 % / слева; `musicSquareWidget`: только вкл./выкл. ячейки обложки в верхнем ряду; если обложки нет, область прозрачная), `mediaShowPlayerHeaderIcon` (иконка плеера в заголовке; полный + square; по умолчанию вкл.), `mediaShowTrackInfo` (только `musicCoverWidget`: исполнитель и трек поверх обложки; по умолчанию вкл.), `mediaControlsHeightPercent` (только `musicWidget` и `musicCoverWidget`: высота кнопок 5–50 % высоты плитки; по умолчанию 35 % / 15 %; `null` — дефолт типа; у square не используется), `appWidgetId` (сторонний виджет Android)
- `launcherAppPackage` + режим запуска: `launcherLaunchMode` (`fullscreen` / `freeform` / `stock_window` / `virtual_display`) — для ярлыка приложения; legacy `launcherFreeformEnabled` + `launcherFreeformSide` / `launcherFreeformPercent` (20–80, шаг 10) по-прежнему читаются. Для `freeform` опциональный `launcherFreeformOverlayPage` выбирает страницу главного экрана в соседнем overlay (`null` / прочерк — не менять). Опция `launcherFreeformOverlayCrop` (`true`) рисует MainScreen в полном размере дисплея и **обрезает** его по окну overlay (viewport), а не сжимает под `w×h`. `stock_window` — штатное окно Adayo A10 (`com.adayo.launcher.LAUNCH_APP` → ActivityView). `virtual_display` — запуск через localhost ADB (`am start --display <id>`): в плитке хранятся `launcherVirtualDisplayId` + разрешение `launcherVirtualDisplayWidthPx`/`HeightPx` (для remap после рестарта лаунчера); при запуске всегда `am force-stop` затем `am start --display` (перенос / relocate); legacy `launcherVirtualDisplayLaunchPolicy` в JSON игнорируется; общий кэш списка дисплеев (id + разрешение) — в настройках приложения (`hu_virtual_displays_json`), кнопка «Обновить список» включает ADB TCP только если :5555 ещё не слушает, опрашивает `dumpsys display`, сохраняет список и **возвращает** TCP лишь если эта сессия его включала; в пикере **скрыт display 0**; при тапе по ярлыку TCP включают при необходимости, dumpsys + remap по w×h, запускают приложение и **оставляют** TCP включённым.
- `useMbCanVhal`, `httpRequestYaml` (редактор: «Вставить из буфера» — текст буфера в YAML как есть; «Яндекс — маршрут до точки» / «Яндекс — открыть на точке» полностью переписывают YAML на `yandexnavi://build_route_on_map?lat_to=…&lon_to=…` или `yandexnavi://show_point_on_map?lat=…&lon=…`, координаты берутся из буфера — сырая пара или ссылка Яндекс Карт; если YAML уже не стандартный (`url: "http://"`, пустой считается стандартным), сначала спрашивается подтверждение; пока YAML стандартный, перепись без диалога; если широту/долготу не извлечь, YAML не меняется), поля поездки (`tripWidgetSource`, `tripMetricFieldId` для `tripMetricWidget`), `obdPidId` (для `obdMetricWidget`), `avgFuelConsumptionSource` (только `averageFuelConsumption`), `fuelLitersDisplayMode` (только плитки с литрами: `fuelLevelLiters` / `fuelLevelLitersActual` / литровая часть `fuelLevelWidget` — остаток или до полного бака; единица в обоих режимах — `unit_liter` («л» / «l»), заголовок to-full — `data_title_fuel_to_full`; по умолчанию остаток, в JSON не пишется), `selectedDriveMode` (кнопка режима), `selectedDriveModes` (цикл режимов) и др.
- `automationTriggerId` (только `automationTriggerWidget`): ID триггера до 32 символов, регистр важен; пустой — плитка всегда неактивна
- `buttonBinding` (опционально, главный экран и плавающие панели): привязка одной физической кнопки к плитке. JSON-объект `{"type":"hard_key","keyCode":115}` / `{"type":"esp_ble","mac":"aa:…","btn":1}` / `{"type":"esp_gpio","ch":0}`. В UI: список кнопок руля/дверей (как в автоматизациях) + ручной код; для Shelly черновик с пустым MAC остаётся выбранным, пока не выбран пульт (в JSON пустой MAC не сохраняется). Дублирует одиночное и двойное нажатие по плитке, пока панель на экране и не свёрнута. Shelly: `press`→single, `double`→double; руль и ESP-вход: synthesized `single`/`double` (как в автоматизациях). Многозонные плитки (dual seat, music, blow panel, page selector) не поддерживают. На вкладке «Плитки» поле не активно.
- `hvacTempStepTenths` (только виджеты температуры климата: `hvacTempLeft/RightWidgetHorizontal/Vertical`): шаг ± в десятых °C, **5** = 0,5 °C (по умолчанию, в JSON не пишется), **10** = 1,0 °C. При 1,0 дробное значение сначала выравнивается к целому в сторону нажатия (22,5 + → 23,0, 22,5 − → 22,0), дальше ±1,0. Настройка — вкладка «Поведение» редактора плитки.
- Глобальный **вид климат-контроля** (Настройки → Автомобиль: обычный / однозонный / двухзонный, ключ `vad.dashing.tbox.climate_control_type`) скрывает из пикера плитки AUTO / SYNC / пассажирскую температуру, когда режим их не поддерживает. Уже поставленные плитки не удаляются. Веб-панель читает режим напрямую (`GET /v1/health` → `climateControlType`). Телефон — через BLE page 1 `body[9]` (`climateLayout`): ГУ кладёт значение в USB `phoneSnap.layout`, компаньон (fw **0.12.2+**) пишет его в sealed page 1; без поля/`0xFF` телефон считает dual-zone.
- Глобальный **вид круиз-контроля** (ACC / CCS) задаёт путь для `accCruiseWidget` / `cruiseStatusWidget`; выбор типа на плитке убран.
- `roadMatchHeadingUp` (только `roadMatchMapWidget`: follow-камера по курсу; по умолчанию выкл.; пишется в JSON только при `true`)
- `speedCamShowOnMap` (только `roadMatchMapWidget`: маркеры ближайших камер/радаров SpeedCamOnline на плитке карты; по умолчанию выкл.; пишется в JSON только при `true`)
- `mapsCamShowCameras` / `mapsCamShowCurrentLimit` / `mapsCamShowAheadLimit` / `mapsCamLookaheadDistanceM` / `mapsCamRadarHoldDistanceM` / `speedCamOverageKmh` (только `osmSpeedLimitWidget`: колонки по умолчанию вкл.; дальность впереди **1000** м (300–3000, шаг **10** м); удержание лимита радара **500** м (50–3000, шаг **10** м); допуск превышения **18** км/ч (шаг **1**); в JSON пишутся только отличия от дефолтов). Старый ключ `speedCamWidget` удалён из каталога и очищается при загрузке конфига.

Сериализация: `WidgetConfigCodec.kt` (при сохранении пишутся `titleScale` / `iconScale` / `textScale`; legacy `scale` при импорте копируется во все три). `titleScale` влияет только на строку заголовка плитки; прочий текст (в т.ч. с ролью TITLE) — `textScale`. Загрузка в runtime: `loadWidgetsFromConfig()`. Отступы ячейки применяются обёрткой `WidgetCellContentPadding` в сетке панели / вкладки «Плитки». Цвета, скругление и внешний отступ контролов резолвятся в `WidgetControlAppearance` и прокидываются через `LocalWidgetControlAppearance`. Индикация нажатия плитки (`combinedClickable` / ripple) живёт **внутри** `DashboardWidgetScaffold` / `ExternalAppWidgetItem` Card с тем же `shape`, что и фон (`panelTileCornerShape`), поэтому клип совпадает со скруглением и с внутренним прямоугольником после отступов ячейки (`shape = 0` — обычный прямоугольник).

### Ярлык приложения: список установленных приложений

Одинарный тап по плитке **«Ярлык приложения»** запускает выбранный пакет в настроенном режиме
(`fullscreen` / `freeform` / `stock_window` / `virtual_display`). **Двойной тап** (любой режим) —
только `am force-stop <package>` через localhost ADB **без** повторного запуска (вкладку ADB
открывать не нужно: ephemeral `LocalhostAdbSession`, при «сыром» сбое connect — один повтор).
Если сессию ADB открыть не удалось (TCP / connect) — **без toast** (best-effort close; ошибка
в журнале `LOCAL_ADB`); при ошибке самой команды shell — toast как в расширенном «Списке
программ» (`app_list_adb_toast_fail`). Код: `forceStopAppFromWidget` →
`AdbAutomationActions.forceStopPackage`.

### Выбор страницы главного экрана

Виджеты **«Выбор страницы главного экрана»** (`mainScreenPageSelectorWidgetHorizontal` / `mainScreenPageSelectorWidgetVertical`, раздел «Система»): ряд или колонка из **1…N** кнопок с номером страницы (`N` = `mainScreenPageCount` в настройках). Активная страница подсвечивается control active/inactive colors (как панель обдува). Тап по номеру переключает главную; повторный тап по уже активной — no-op. В **оконном режиме** (overlay) пишет в `currentPageWindowMode` и снимает freeform session pin, как ручной свайп страниц. В каталоге вкладки **«Плитки»** типы скрыты (`WidgetsRepository.isOfferedOnMainDashboardTab`); доступны только на панелях главного экрана и плавающих панелях. Панель с виджетом по-прежнему привязана к одной странице (на другую автоматически не переносится).

### Набрать номер (HFP)

Виджет **«Набрать номер»** (`phoneDialWidget`, раздел «Система»): одиночный тап → исходящий звонок через штатный Telecom (`Intent.ACTION_CALL` + `tel:`) на сохранённый номер при активном Bluetooth HFP Client. Во время `dialing` / `active` / `held` / `incoming` тап вызывает `hangupCall()` (для входящего — reject), а не новый исходящий. Одинаковый путь на A9 и A10. В каталоге вкладки **«Плитки»** тип скрыт (`isOfferedOnMainDashboardTab`); доступен только на панелях главного экрана и плавающих панелях.

Поля конфига: `dialPhoneNumber`, `dialShowNumber` (по умолчанию вкл.), `dialConfirmBeforeCall` (по умолчанию выкл.), плюс обычные `showTitle` / `customTitle`. Номер сохраняется как введён; при звонке отбрасываются пробелы, `-`, `.`, скобки; допустимы цифры, `+` в начале, `*`, `#` — с другими символами виджет не сохраняется. Если номер скрыт — на лице плитки по центру показывается заголовок (имя абонента); `titlePosition` в этом режиме не применяется. Без HFP — toast с ошибкой, keypad не открывается. HFP-гейт смотрит не только `getProfileConnectionState(HEADSET_CLIENT)`, но и `connectedDevices` прокси / broadcast соединения (на OEM адаптерный state иногда врёт при живом Telecom HFP). Нужны манифест и runtime `CALL_PHONE` (запрашивается вместе с `ANSWER_PHONE_CALLS` — та же группа «Телефон»). Индикатор на плитке (точка): жёлтый `dialing`, зелёный `active`, синий `incoming`, оранжевый `held`; в `idle`/`unknown` точки нет.

Запрос разрешения и диалог «Позвонить …?» показывает прозрачная `PhoneDialCallActivity`: плавающие панели и главный экран в оконном режиме рисуются в `ComposeView(service)`, где нет ни `ActivityResultRegistry`, ни окна для `Dialog`. Если разрешение уже есть и подтверждение выключено — звонок идёт сразу из плитки, без промежуточной Activity.

### Системные «Назад» и «Домой»

Виджеты **«Назад»** (`androidNavBackWidget`) и **«Домой»** (`androidNavHomeWidget`), раздел «Система»: иконка без состояния вкл/выкл (неактивные цвета контрола, как у складывания зеркал). Одиночный тап вызывает `AccessibilityService.performGlobalAction` (`GLOBAL_ACTION_BACK` / `GLOBAL_ACTION_HOME`) через `OverlayAccessibilityService` — мягкая навигация Android, не аппаратные кнопки CAN. Если служба ещё не подключена, тап включает её тем же путём, что «Панели поверх штатных баров» (`OverlayAccessibilityEnabler`, при необходимости автовыдача `WRITE_SECURE_SETTINGS` через localhost ADB), ждёт подключение до 3 с и выполняет действие. Пока плитка любого из этих типов есть в конфиге вкладки «Плитки», главного экрана или плавающей панели (в том числе на выключенной панели), `BackgroundService` держит службу включённой. Снятие плиток службу **не** выключает: единственный выключатель — переключатель «Панели поверх штатных баров»; если плитки ещё стоят, коллектор включает службу снова, чтобы выключение опции панелей не отбирало Back/Home. В каталоге вкладки «Плитки» типы доступны (как `appListWidget`). Иконки `dashboard.system.nav_back` / `dashboard.system.nav_home` (`ic_widget_nav_back` / `ic_widget_nav_home`). Заголовок по умолчанию выключен; `showTitle` / `titleOverride` / `iconScale` как у прочих иконок. Те же действия в автоматизациях и External API: `nav_back` / `nav_home` (класс `confirm`).

### Заставка

Виджет **«Заставка»** (`screensaverWidget`, раздел «Система»): одиночный тап показывает полноэкранный overlay **всегда** как `TYPE_ACCESSIBILITY_OVERLAY` через `OverlayAccessibilityService` (ensure + ожидание bind до 3 с; без службы — toast, без тихого fallback на `TYPE_APPLICATION_OVERLAY`). Размер окна — **real** metrics дисплея (`getRealMetrics` / `maximumWindowMetrics`) с `FLAG_LAYOUT_NO_LIMITS`, а не `MATCH_PARENT`: на A10 `MATCH_PARENT` сжимается до app-области над `CarNavigationBar` (1920×960 при баре 960–1080), и нижний Home/apps/climate strip остаётся видимым. Повторный тап / binding / API show, пока overlay уже вверх, — **no-op**. Плавающие панели под заставкой **не** скрываются; при общем `TYPE_ACCESSIBILITY_OVERLAY` («Панели поверх штатных баров») remount/`addView` панелей снова поднимает заставку поверх (`ScreensaverOverlayController.ensureOnTop`). Анимация экрана под заставкой **скрывается** (overlay снимается, step/draw не крутятся); после hide заставки восстанавливается, только если была включена до/во время заставки. `FLAG_KEEP_SCREEN_ON` на окне **не** ставится (ГУ сам не уходит в sleep).

На вкладке «Поведение» плитки: **один** слот фона (цвет или картинка в `screensaver_backgrounds/`, дефолт чёрный; без light/dark), часы XOR — выкл. / digital `HH:MM` / analog (цвет и размер), dismiss — single / double anywhere на overlay (снимок режима при show). Сохранённый `long_press` при чтении становится single. Плитка доступна на вкладке «Плитки», панелях ГЭ и плавающих; `buttonBinding` single **или** double → show (на ГЭ/floating; на вкладке «Плитки» binding по-прежнему не активен, как у остальных плиток). При смерти a11y-службы / destroy сервиса overlay-состояние сбрасывается (повторный show снова работает). Hide снимает окно через `removeViewImmediate` и только после этого уничтожает composition; если окно осталось attached, контроллер не обнуляет view и не ставит «скрыта», чтобы повторный hide / `screensaver_hide` мог снять слой. `ensureOnTop` кратко снимает и снова добавляет то же окно (содержимое заставки при этом создаётся заново: при detach Compose останавливает recomposer окна, и сохранённая composition перестала бы обновлять часы и реагировать на тап); если после снятия `addView` не удался, вызывается hide. Одновременные show выполняются по очереди; hide, пришедший до появления окна, отменяет показ. При show снимаются leftover fullscreen-окна с title `TBox Screensaver`. При сбое Compose/UI, необработанном исключении или destroy хоста заставка закрывается; если окно всё ещё attached, оно помечается `FLAG_NOT_TOUCHABLE` и скрывается, контроллер view не забывает. Автоматизации / External API: `screensaver_show` / `screensaver_hide` (класс `confirm`); без явной плитки `screensaver_show` берёт первую **кастомную** заставку (dashboard → floating → main), иначе первую любую / дефолты. Иконка `dashboard.system.screensaver` (`ic_widget_screensaver`). Idle auto-show, секунды и дата — вне v1.

### Анимация экрана

Виджет **«Анимация экрана»** (`ambientEffectWidget`, раздел «Система»): одиночный тап показывает полноэкранный декоративный overlay. По умолчанию — `TYPE_APPLICATION_OVERLAY` (тот же слой, что у плавающих панелей без «Панели поверх штатных баров»). Если этот переключатель включён **и** `OverlayAccessibilityService` уже подключена (тот же путь, что у панелей), overlay поднимается как `TYPE_ACCESSIBILITY_OVERLAY` на WindowManager службы, чтобы remount/`ensureOnTop` мог поставить анимацию поверх a11y-панелей. Службу доступности анимация **сама не включает и не ждёт**: без уже подключённой службы остаётся `TYPE_APPLICATION_OVERLAY` (под a11y-панелями, если они на верхнем слое). Для application-overlay нужно разрешение «Поверх других окон» (`SYSTEM_ALERT_WINDOW`); без него — toast. Показ идёт из application context, поэтому плитка и автоматизации работают, когда Monitor в фоне или главное окно в области Adayo. Размер окна — real metrics с `FLAG_LAYOUT_NO_LIMITS`. Окно ставит `FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE`: клики, прокрутка и другие плитки работают как обычно, overlay касания не перехватывает. На application-слое, как и плавающие панели, окно лежит под штатными барами SystemUI; на a11y-слое — выше баров вместе с панелями. При смерти a11y-службы, если анимация была на этом слое, overlay сбрасывается.

Правило одного overlay: одновременно показывается **один** эффект. Повторный тап **той же** плитки (тот же `panelStorageId` + индекс), которая его включила, снимает overlay. Тап **другой** плитки «Анимация экрана» заменяет эффект, прозрачность, плотность, скорость, размер частиц и лимит кадров снимком этой плитки. Старт из автоматизации / API тоже заменяет текущий overlay; источник тогда `automation`, поэтому следующий тап любой такой плитки включает её эффект, а не выключает overlay (выключение — повторный тап той же плитки или `ambient_effect_stop`). Пока вверх заставка, ambient не монтируется (запрос `ambient_effect_start` только откладывается); после снятия заставки отложенный/ранее активный эффект возвращается, а явный stop под заставкой отменяет восстановление.

На вкладке «Поведение»: эффект (снежинки, бабочки, дождь, осенние листья, светлячки, пузыри, искры/конфетти, лёгкий туман, звёздное небо с редким мерцанием, лепестки, сердечки); прозрачность 0…85 % (0 % — эффект полностью виден); плотность объектов 40…120 % шагом 10 (по умолчанию 80 % от базового числа частиц эффекта; на максимуме звёзд около 84, дождя около 67); скорость движения 40…160 % шагом 10 (по умолчанию 100 % — исходная скорость эффекта); средний размер частиц 50…150 % шагом 10 (по умолчанию 100 % — исходный размер; у тумана size % выше 100 % не увеличивает пятна, базовый радиус ~90…180 px и жёсткий потолок 180 px, база частиц 6 — чтобы overdraw на ГУ A9/A10 оставался лёгким); лимит кадров 10 / 15 / 20 / 30 кадр/с (по умолчанию 15, не 60). Поля JSON: `ambientEffectKind`, `ambientEffectOpacity`, `ambientEffectDensity`, `ambientEffectFps`, `ambientEffectSpeed`, `ambientEffectSize`. Снимок этих полей берётся в момент показа. Плитка доступна на вкладке «Плитки», панелях ГЭ и плавающих; `buttonBinding` single **или** double → тот же toggle. Автоматизации / External API: `ambient_effect_start` / `ambient_effect_stop` (класс `confirm`). Start хранит те же поля в `stringValue`: `kind=snow;opacity=0.75;density=80;fps=15;speed=100;size=100` (`kind` — snow/butterflies/rain/leaves/fireflies/bubbles/sparks/fog/stars/petals/hearts; `opacity` 0.15…1.0 как у плитки; `density` 40…120 шагом 10; `fps` 10/15/20/30; `speed` 40…160 шагом 10; `size` 50…150 шагом 10). Если `speed` или `size` нет в строке, берутся 100 %. Пустой `stringValue` берёт первую **кастомную** плитку (dashboard → floating → main), иначе первую любую / дефолты (снег, opacity 0.75, плотность 80, 15 кадр/с, скорость 100 %, размер 100 %). Start заменяет уже показанный эффект. Stop параметров не имеет. Иконка `dashboard.system.ambient_effect` (`ic_widget_ambient_effect`). При destroy сервиса overlay сбрасывается. Окно по-прежнему `FLAG_NOT_TOUCHABLE`.

### Список программ

Виджет **«Список программ»** (`appListWidget`, раздел «Система»): по нажатию открывает диалог со всеми launchable-приложениями (тот же источник, что у «Ярлык приложения»), по алфавиту, с иконкой и названием. Вверху диалога — поле **поиска** (фильтр по подстроке в названии или имени пакета, без учёта регистра; пустой запрос показывает полный список). Тап по иконке/названию строки сразу запускает приложение тем же путём, что и кнопка **Открыть** (обычный fullscreen через `getLaunchIntentForPackage` — без stock_window / freeform / virtual_display). Справа у каждой строки: **Открыть**; на Android 10 (Adayo/VHAL) дополнительно **Открыть в окне** (`stock_window` / `AdayoStockAppWindow`, тот же путь, что режим «Окно приложений (лаунчер)» у ярлыка — показывается, если установлен `com.adayo.launcher` или выбран режим ГУ Android 10; на A9 кнопки нет); далее **Скрыть из списка** / **Вернуть в список**, **Удалить** (сначала подтверждение в TBox, затем системный `ACTION_DELETE` / `package:`; для чистых system-пакетов кнопка disabled). Кнопки скрытия/удаления/ADB-действий только выполняют своё действие и приложение не запускают. Список программ при показе системного диалога удаления **не закрывается** (закрывается только окно подтверждения). В манифесте объявлен `REQUEST_DELETE_PACKAGES` (нужен с Android 9). Скрытые пакеты хранятся в настройках (`app_list_hidden_packages`) и действуют **только** в этом списке (не путать с системным `pm hide`). Переключатель **«Показать скрытые»** внизу справа — только на время открытого диалога. Рядом с **«Закрыть»** — **«Расширенный»**: полный список установленных пакетов (включая уже hidden/disabled), статус строки (скрыт / отключён / запущен по ADB `pm list` / `ps`); обычные кнопки строки (**Открыть** / **Скрыть** / **Удалить**) остаются, плюс меню **«Действия»** (`pm hide`/`unhide`, `pm disable-user`/`enable`, `am force-stop`) с подтверждением и toast (без диалога reboot). На A10 `pm hide`/`unhide` идут через `su 0` при наличии `su` (у shell нет `MANAGE_USERS`); на A9 — обычный `pm hide` без root. Пока режим включён, localhost ADB TCP держится доступным; при выходе из режима или закрытии диалога TCP восстанавливается только если его включала эта сессия. Иконка плитки — `dashboard.system.app_list` (заменяется в «Настроить иконки…»). Заголовок плитки настраивается как у ярлыка (showTitle / customTitle; позиция по умолчанию снизу). Диалог хостится только в `MainActivity` (`TboxApp`): Compose `Dialog` нельзя показать из оконного overlay главного экрана (`FLAG_NOT_FOCUSABLE`). Тап по плитке в оконном режиме сначала выходит в обычный fullscreen (`exitWindowModeToFullscreen`), затем открывает диалог.


Пикер приложений (виджет «Ярлык приложения», автоматизации, медиа, скрытие панелей) держит **in-process кэш** списка launchable-пакетов с декодированными иконками (`LaunchableAppsCatalog`), чтобы повторное открытие диалога не гоняло `PackageManager` заново. Кэш сбрасывается при `PACKAGE_ADDED` / `REMOVED` / `CHANGED` / `REPLACED` (watcher с `Application`) и при возврате UI, если набор launchable-пакетов изменился — иначе новое приложение не появляется в списке до перезапуска TBox Monitor.

### Ярлык приложения: штатное окно лаунчера (A10)

На Android 10 Adayo дополнительно доступен режим **`stock_window`**: intent `com.adayo.launcher.LAUNCH_APP` в пакет `com.adayo.launcher` с extra `app_pkg` (опционально `app_cls` / `app_action`). Лаунчер поднимает приложение в своём `ActivityView` (правая панель ~1327×865). В настройках плитки это пункт **«Окно приложений (лаунчер)»** в «Режим запуска»; показывается, если установлен `com.adayo.launcher` или выбран режим ГУ Android 10. При ошибке start — fallback на обычный fullscreen. Не путать с freeform TBox (companion + overlay).

### Ярлык приложения: виртуальный дисплей (ADB)

Режим **`virtual_display`**: запуск целевого приложения на выбранном дисплее ГУ через localhost ADB (`am start --display <id> -n package/activity`), в обход обычного `startActivity` на display 0. Список дисплеев **общий** (настройки `hu_virtual_displays_json`), по умолчанию пуст; на вкладке «Поведение» у ярлыка — выпадающий список и кнопка **«Обновить список»** (если TCP :5555 ещё не слушает — кратко включает ADB TCP → `dumpsys display` → сохраняет id и разрешение всех дисплеев → **возвращает TCP только если эта сессия его включала**; если порт уже был открыт, TCP не трогают — так же, как auto-grant разрешений / `WRITE_SECURE_SETTINGS`). В пикере **не показывается display 0** (корневая панель); для выбора нужны inset VD (на Jetour обычно ~1320×856).

В плитке сохраняются `launcherVirtualDisplayId` и разрешение (`launcherVirtualDisplayWidthPx` / `HeightPx`). Перед запуском (и при обновлении списка) id **пересчитывается** по размеру (±2 px) / роли inset app VD (`VirtualDisplayTargetResolver` + `pickAppVirtualDisplay`): после рестарта `com.adayo.launcher` сырой id часто меняется. Если совпадения нет — запуск блокируется с понятной ошибкой.

Если приложение уже открыто на другом дисплее, запуск **всегда** делает перенос: `am force-stop <pkg>`, затем `am start --display N`. Отдельной политики / UI-выбора нет; legacy JSON-ключ `launcherVirtualDisplayLaunchPolicy` (`relocate` / `new_instance`) при загрузке игнорируется и больше не пишется.

При тапе по ярлыку TCP включают только если порт был закрыт, выполняют dumpsys + remap + force-stop + старт, отключают сессию ADB, но **оставляют TCP включённым**. Тот же режим доступен в действии автоматизации **«Запустить приложение»** (`launchMode=virtual_display` + `virtualDisplayId` / size). Код: `adb/VirtualDisplayAdb.kt`, `adb/VirtualDisplayTargetResolver.kt`, `adb/LocalhostAdbSession.kt`, `HuDisplayDumpParser`. Все ephemeral localhost-сессии (grants, VD, automations, AppList advanced) ходят в adbd через `AdbRepository.withTcpShellSession`: если вкладка ADB уже держит TCP к тому же `host:port`, соединение **переиспользуется** (один клиент + mutex); если вкладка не подключена — открывается короткий сокет (каждый consumer может стартовать сессию). Отдельно `AdbConnection` игнорирует «опоздавшие» CLSE/OKAY/WRTE от предыдущего shell-stream — иначе на ГУ бывает `ADB CLSE local id mismatch` даже без вкладки ADB (типично для «Выдать все» с несколькими командами).

### Ярлык приложения: режим окна (freeform + overlay)

Не системный split-screen, а **freeform companion** (как farmerbb/Taskbar) плюс **отдельный overlay** с полноценным главным экраном TBox:

1. Якорь 1×1 (`FreeformInvisibleAnchorActivity`) + `setLaunchWindowingMode(5)` / `setLaunchBounds` для приложения-компаньона (координаты **виртуального / activity-дисплея** ГУ, не всей физической панели). Если выбран `displayId=0` (эмулятор / один экран), `setLaunchDisplayId` **не** вызывается — иначе на части образов freeform bounds сбрасываются в fullscreen. На inset app VD (`displayId≠0`) — `createDisplayContext` + `setLaunchDisplayId`.
2. Рядом — overlay с `MainScreen` (`FloatingOverlayController.showMainScreenWindow`):
   - по умолчанию **авто-геометрия**: complementary-прямоугольник рядом с companion в том же пространстве, что и freeform;
   - overlay вешается через `WindowManager` из `createDisplayContext` / `createWindowContext` для сохранённого `activityDisplayId` (`FreeformDisplaySpaces`): выбирается inset app VD (на Jetour обычно не `displayId=0`, а меньший VD вроде `5:1320×856`), иначе проценты считаются от «почти полного» экрана;
   - если авто выключено — геометрия из **Настройки главного экрана → Оконный режим** (компактные поля W/H и X/Y, как у плавающих панелей);
   - **`launcherFreeformOverlayCrop`:** MainScreen layout = полный размер activity/VD, сдвиг на `(-x, -y)` окна overlay и `clipToBounds` — виден фрагмент полного экрана без сжатия; кнопки ×/□ остаются в координатах окна overlay (`MainScreenWindowOverlayLayout`). Без опции MainScreen просто `fillMaxSize` в окне (сжимается).
3. При входе в оконный режим **`MainActivity` закрывается** (broadcast `ACTION_FINISH_FOR_WINDOW_MODE`), чтобы не было двух экземпляров главной. Если пользователь снова вручную запускает `MainActivity`, пока overlay главного экрана ещё открыт, оконный режим завершается (overlay и якорь снимаются; companion force-stop не делается). Interest mbCAN/VHAL и media selection у overlay используют отдельные sourceId (`main-screen-window-*`), чтобы dispose Activity не снимал подписки панелей overlay.
4. В overlay — две перемещаемые угловые кнопки (только в оконном режиме):
   - **×** — выход из оконного режима (снять overlay и якорь, сбросить сессию); `MainActivity` не поднимается;
   - **□** — то же плюс снова открыть fullscreen `MainActivity` (как прежнее поведение ×).
   Companion force-stop не делается. На fullscreen-главной эти кнопки не показываются.
5. Правила скрытия/показа плавающих панелей по Usage Stats продолжают работать и в оконном режиме (с debounce и безопасным sync). Смена foreground сама по себе оконный режим не закрывает.
6. Смена companion (другой ярлык с оконным режимом): полный выход из оконного режима (как кнопка закрытия: снять overlay и якорь, без MainActivity), пауза settle, затем запуск нового companion. Предыдущее приложение force-stop не делается.
7. Повторный тап по **тому же** ярлыку с оконным режимом: снова запускает companion в freeform и показывает overlay главного экрана, если его сейчас нет (`showMainScreenWindow` идемпотентен — второго overlay не создаёт). Выход из режима только кнопками overlay (**×** / **□**), не повторным тапом ярлыка.
8. Для каждого ярлыка можно выбрать страницу overlay из текущего диапазона страниц главного экрана или прочерк «не менять». Явная страница нормализуется по актуальному `pageCount` и закрепляется как **session pin** в `FreeformCompanionSession`: смена темы/режима движения продолжает обновлять fullscreen `currentPage` и дефолтный `currentPageWindowMode` новой темы, но не переключает видимый overlay этого companion. Ручной свайп overlay снимает pin и сохраняет выбранную страницу в `currentPageWindowMode` активной темы. После выхода в fullscreen открывается `currentPage` текущей темы. Прочерк запускает без pin, поэтому overlay следует `currentPageWindowMode` темы.
9. Ярлык в **обычном** режиме (`fullscreen` / `stock_window`), пока активен оконный режим: полный выход (снять overlay и якорь, без MainActivity), затем запуск целевого приложения — иначе overlay главного экрана остаётся поверх и перекрывает его. То же при fallback на fullscreen, если freeform/stock запуск не удался.

Требуется поддержка freeform на ГУ. На Adayo Android 10 (Jetour) `FEATURE_FREEFORM_WINDOW_MANAGEMENT` / `enable_freeform_support` часто **не** выставлены, но `setLaunchWindowingMode(5)` + `setLaunchBounds` всё равно работают — `hasFreeformSupport` учитывает наличие `com.adayo.launcher` и режим ГУ Android 10, а не только feature-флаги. Код: `freeform/FreeformLaunchHelper.kt`, `FreeformDisplaySpaces`, `FreeformLaunchBounds`, `FreeformCompanionSession`, `MainScreenWindowOverlayUI`, `BackgroundService` `ACTION_SHOW/HIDE_MAIN_SCREEN_WINDOW`.

---

## Редактор плитки и панели (полноэкранный)

Вместо диалога — **полноэкранный редактор** `WidgetEditorScreen` (`ui/WidgetEditorScreen.kt`). Три обёртки в `DashboardTab.kt` сводятся к общему `WidgetEditorHost`:

| Обёртка | Где вызывается | Поверхность (`WidgetEditorSurface`) | Сохранение |
|---------|----------------|-------------------------------------|------------|
| `WidgetSelectionDialog` | Вкладка «Плитки» | `MAIN_TAB` | `saveDashboardWidgets` |
| `MainScreenPanelWidgetSelectionDialog` | Главный экран | `MAIN_SCREEN_PANEL` | `saveMainScreenDashboardWidgets` |
| `FloatingOverlayFloatingPanelWidgetSelectionDialog` | Редактирование overlay | `FLOATING_PANEL` (рисуется внутри окна, `inWindow = true`) | `saveFloatingDashboardWidgets` |

Вкладка «Плитки» и панели ГЭ открывают редактор в полноэкранном `Dialog`; плавающие панели — внутри окна MainActivity (A10 Adayo: `Dialog.show()` может упасть с `BadTokenException`).

**Раскладка экрана**

- **Шапка**: заголовок («Плитка N» / «Настройки панели»), имя панели, переключатель **Плитка / Вся панель** (только панели ГЭ и плавающие), ✕.
- **Слева**: **превью** панели (сетка, фон панели, цвета/картинка фона плитки, скругление, отступы, типографика и масштабы как у живых плиток; фейковые значения с единицами или намёк на контролы; переключатель День/Ночь), навигация **‹ N / M ›**, буфер (Копировать / Вставить / Вставить без типа или буфер панели), описание выбранного типа.
  - Тап по плитке превью — перейти к её настройке (правки текущей плитки остаются в черновике).
  - Долгое нажатие и перетаскивание — поменять плитки местами (`swapTiles`); плитка-редактор «едет» вместе с перемещённой. HTTP-плитки не перемещаются: их иконки хранятся по позиции.
- **Справа** — вкладки уровня:
  - Плитка: **Тип** (разделы + «Недавние» + «На этой панели», поиск по всем типам, «Было: …» с возвратом, очистка плитки; сторонний виджет Android), **Вид** (заголовок/значение, масштабы `titleScale` / `iconScale` / `textScale` степперами, шрифт и выравнивание, скругление с пресетами, отступы со связкой «одинаковые со всех сторон», геометрия контролов с «По умолчанию»), **Цвета** (таблица День/Ночь для текста, фона и четырёх цветов контролов; кнопки «Ночь = День» / «День = Ночь»; картинка фона плитки отдельно для дня и ночи; переключатель «Цвета по умолчанию» для контролов), **Поведение** (все опции конкретного типа: музыка, лаунчер, HTTP, автоматизации, mbCAN/VHAL, карты, поездки, OBD и т. д.).
  - Вся панель: **Общее** (имя, страница — только ГЭ, действие по клику, индикатор TBox), **Размер и место** (схема экрана: перетаскивание панели двигает её, уголок справа снизу меняет размер; кнопки «По центру»; точные значения степперами — у панелей ГЭ ширина/высота в % экрана и X/Y в % свободного хода, как в настройках; у плавающих — px физического экрана по умолчанию, с учётом «Перемещать за пределы экрана»), **Сетка** (визуальный выбор 15×15 тапом/протяжкой + степперы строк/столбцов, предупреждение о плитках за пределами новой сетки, расстояние между плитками, **«Применить вид»** — копирование вида и цветов текущей плитки на отмеченные на превью плитки без смены типа; картинки фона не копируются), **Фон** (`PanelBackgroundAppearanceSettingsSection`), **Сворачивание** (схема панели: тап по краю выбирает сторону, перетаскивание полосы меняет положение; длина/положение/цвет отдельно для «Развёрнута» / «Свёрнута», толщина и зона касания, жесты).
- **Низ**: «Удалить панель» (двойное подтверждение; панели ГЭ и плавающие — для floating тот же отложенный сценарий, что в настройках), индикатор несохранённых изменений, «Отмена», «Сохранить».

**Черновик и сохранение**

- Состояние — `WidgetSelectionDialogState` (`editingIndex`, `level`, вкладки, `previewDark`, `gridSelection`). Чистая логика (сетка, swap, применение вида, слот картинки фона, геометрия полосы сворачивания) — `ui/WidgetEditorLogic.kt`, тесты — `WidgetEditorLogicTest`.
- Переход к другой плитке пишет изменённую плитку в `wholePanelWidgetsDraft`; «Сохранить» пишет весь черновик одним вызовом `applyWidgetSelectionChanges` (история графиков сбрасывается у всех изменённых плиток).
- Поля «Всей панели» подгружаются из сохранённого конфига при первом открытии уровня «Вся панель» (`syncWholePanelDraftFrom*` + `markWholePanelDraftSeeded`); до этого превью использует сохранённую сетку.
- Размер и положение панели сохраняются только если их меняли на вкладке «Размер и место» (`editedWholePanelPlacement`): иначе панель ГЭ с дробными `relX/relW` после «Сохранить» округлилась бы до целых процентов. Открытый плавающий overlay подхватывает новую геометрию из конфига сразу.
- Закрытие с несохранёнными изменениями (✕, «Отмена», «Назад») спрашивает подтверждение. Смена темы день/ночь не сбрасывает черновик.
- Перед запуском `WidgetPickerActivity` (сторонний виджет) остальные несохранённые правки сохраняются (`writeEditingTile = false`): активность сама перезаписывает конфиг панели.
- Картинка фона плитки пишется в слот `resolveTileBackgroundStorageSlot`: после перестановки или вставки слот, равный позиции, может принадлежать другой плитке.
- «Недавние» типы — в памяти процесса (`WidgetEditorRecentTypes`), не сохраняются.

Буфер (`WidgetDialogClipboard`): два независимых in-memory буфера — настройки плитки и настройки «Всей панели» (включая **все плитки** панели — типы и их настройки). Не пишутся на диск; общие для главного экрана, плавающих панелей и вкладки «Плитки». На уровне «Вся панель» видны кнопки панели, на уровне «Плитка» — кнопки плитки. Вставка меняет черновик до «Сохранить»; позиция/размер панели на экране в буфер не входят.

Глобальная палитра пресетов цвета в редакторе: **8** слотов (`SettingsManager.WIDGET_COLOR_PRESET_SLOT_COUNT`), включая типовые голубой `#2180F3` и оранжевый `#F3A721`.

### Сторонний виджет Android

`dataKey = externalAppWidget`. Выбор через `WidgetPickerActivity` (`ACTION_APPWIDGET_PICK`), не через радио-список. Рендер: `ExternalAppWidgetItem` + `AppWidgetHost`.

### Триггер автоматизации

`dataKey = automationTriggerWidget`, секция «Система». Кнопка для связки с автоматизациями:

- **Поле «ID триггера»** в настройках плитки (до 32 символов, регистр важен). Пустой ID — плитка всегда неактивна.
- **Активность** — runtime-only: после запуска приложения все триггер-виджеты неактивны, ничего не сохраняется. Переключается действием автоматизации **«Триггер автоматизации (виджет)»** (`set_automation_trigger_widget`: `stringValue` = ID, `boolValue` = активировать/деактивировать, `intValue` = `2` — переключить на противоположное состояние).
- **Тап** в обычном режиме всегда (независимо от активности) публикует сырое нажатие; движок распознаёт **одиночное** / **двойное** (исключительно, окно = системный double-tap timeout как у других виджетов панели) и запускает автоматизации с триггером **«Нажатие виджета-триггера»** (`widget_pressed`, `triggerId` = тот же ID, `pressKind` = `single`|`double`). Индикатор тапом не переключается. Нажатия при остановленной фоновой службе теряются. Тап в режиме редактирования открывает настройки плитки.
- **Условие автоматизации**: `trigger_widget` (`triggerId` = ID плитки, `active` = ожидаемая активность) — истинно, когда активность плитки совпадает с заданной. См. docs/AUTOMATIONS_AI_JSON_GUIDE_RU.md.
- **Вид**: заголовок занимает всю плитку — по центру, в несколько строк (с обрезкой «…»), размер подбирается под высоту плитки; цвет — активный/неактивный цвет контролов (класс Climate: активный Primary blue, неактивный — цвет текста плитки), настраивается в общем блоке элементов управления.
- Код: `ui/DashboardAutomationTriggerWidget.kt`, состояние — `automation/AutomationTriggerWidgetState.kt`, шина нажатий — `automation/AutomationTriggerWidgetPressEventBus.kt`.

### Камера ГУ

`dataKey = camdWindowWidget`, секция «Система». Плитка просит приложение «Камеры ГУ» (`127.0.0.1:8770`) показать или убрать одно окно.

- **Камера** — входы 8 передняя, 9 задняя, 4 левая, 5 правая, 0 салон, 1 OMS, 3 DMS, плюс штатные калиброванные виды AVM **40–45**. По умолчанию передняя (вход 8). Номера входов не менялись: на машине картинка не совпала с именами штатных XML.
- **Положение и размер** — проценты экрана: слева, сверху, ширина, высота. Окно не выходит за экран, сторона не меньше 5 %. **Поворот** картинки внутри окна: 0, 90, 180 или 270 градусов по часовой. Уходит в той же команде `OPEN`.
- **Одиночное нажатие** отправляет `OPEN`, **двойное** — `CLOSE` этой камеры. В режиме редактирования одиночное нажатие открывает настройки плитки.
- Если «Камеры ГУ» не слушает порт, плитка показывает «Камеры ГУ не отвечают» только после неудачной попытки запустить службу. Служба также стартует сама при загрузке системы. Состояние — вкладка «Информация» и сигналы `camd_service_listening` / `camd_keep_avm_enabled` / `camd_avm_state` / `camd_open_windows` плюс `camd_window_8` / `9` / `4` / `5` / `0` / `1` / `3` (`on`/`off` на каждый вход; общий опрос раз в 5 с, службу не будит), переключатель удержания AVM — «Настройки → Система» и плитка `camdKeepAvmWidget`, те же команды — действия автоматизации `camd_window` и `camd_keep_avm`.
- Код: `CamdWindowWidget.kt`, `ui/DashboardCamdWindowWidget.kt`.

### Удержание штатного AVM (Камеры ГУ)

`dataKey = camdKeepAvmWidget`, секция «Система». Та же команда, что переключатель в «Настройки → Система» и действие `camd_keep_avm`.

- **Заголовок** настраивается (по умолчанию «Держать штатный AVM отключенным»); по центру фиксированная подпись **`AVM`**.
- **Цвета контролов** (класс Climate): **активный**, когда удержание **выкл.** (`keep_avm=0`, штатный AVM работает); **неактивный**, когда удержание **вкл.** (`keep_avm=1`). Без STATUS — приглушённый неактивный.
- **Тап** шлёт `AVM ON` / `AVM OFF` через `CamdWindowClient` (будит службу при необходимости). Состояние берётся из общего опроса `CamdStatusRepository` (STATUS раз в 5 с, без wake); после команды — немедленный refresh.
- Код: `ui/DashboardCamdAvmRecWidgets.kt`.

### Вызов штатного AVM

`dataKey = stockAvmWidget`, секция «Система». Одна плитка для обеих линеек ГУ. По центру подпись **`AVM`**.

- **Тап** открывает штатный круговой обзор тем же способом, что штатный лаунчер. Пакет выбирается по тому, что установлено: `com.adayo.app.avm` или `com.mengbo.avm`. Если пакетов не видно, берётся режим CAN ГУ.
- **Android 9:** сначала `getLaunchIntentForPackage(com.mengbo.avm)` — тот же MAIN/LAUNCHER, что у иконки лаунчера. Если launcher-intent нет, `startService` с action `com.mengbo.avm.showView` и пакетом `com.mengbo.avm`. Старт идёт из видимой Activity: на главном экране это окно Monitor, на плавающей панели — прозрачная `StockAvmLaunchActivity` (как у плитки звонка). Перед вызовом плитка делает `CamdStatusRepository.refreshNow()` и стартует общий опрос STATUS, если он ещё не шёл. Если «Камеры ГУ» держат штатный AVM выключенным (`keep_avm=1`), плитка показывает отказ и сервис не вызывает. Если пакет «Камеры ГУ» установлен, а STATUS после refresh всё ещё пустой, это тоже отказ: пустой кэш не считается отсутствием удержания.
- **Android 10:** broadcast `action.adayo.app.avm.panoramic_parking` в пакет `com.adayo.app.avm`. Повторный тап закрывает окно, если его открыла эта кнопка: так устроен штатный обработчик. При скорости 30 км/ч и выше штатный AVM окно не открывает. Задняя передача не подделывается.
- Код: `StockAvmWidget.kt`, `StockAvmLaunchActivity.kt`, `ui/DashboardStockAvmWidget.kt`.

### Регистратор (Камеры ГУ)

`dataKey = camdRecorderWidget`, секция «Система». Мастер-переключатель dashcam (`REC ON` / `REC OFF`), как действие `camd_recorder`.

- **Заголовок** настраивается (по умолчанию «Регистратор»); по центру **`REC`**.
- **Цвета**: неактивный — регистратор выкл.; активный — вкл., но не пишет (нет носителя/места); **во время записи всегда красный** (`rec_active=1` — сегменты реально пишутся), не из настроек плитки. Нужны «Камеры ГУ» ≥ 0.9.0 (`rec_enabled` / `rec_active` в STATUS; семантика `rec_active` «реально пишется» с 0.9.0).
- **Тап** переключает только мастер (`rec_enabled`); папка и камеры задаются в «Камерах ГУ». Тот же `CamdStatusRepository` (5 с), без таймера на плитке.
- Код: `ui/DashboardCamdAvmRecWidgets.kt`.

---

## Виджеты, пишущие Settings (день/ночь и регулировка зеркал)

| Виджет | Код | Куда пишет | Разрешения |
|--------|-----|------------|------------|
| **Тема день/ночь** (Android 9) | `HeadUnitDayNightRepository` | `Settings.Global` `com.mb.provider.night_mode_auto` (+ чтение `DAY_NIGHT_STATUS`) | `WRITE_SECURE_SETTINGS` (+ доступ «Изменение системных настроек») — только если в Настройки→Прочее включено «Следить за темой… системы» |
| **Тема день/ночь** (Android 10 / Adayo) | `HeadUnitDayNightRepository` | `auto_skin` / `adayo_skin`; ручное — `com.adayo.launcher.SET_THEME`; авто — broadcast `com.adayo.auto.theme` | то же (`WRITE_SECURE_SETTINGS`), только в режиме слежения за системой |
| **Тема день/ночь** (приложение, слежение выкл.) | `HeadUnitDayNightRepository` + `ThemeObserver` | DataStore `app_day_night_theme` → `TboxRepository.currentTheme` | не нужны |
| **Регулировка зеркал** (Android 9) | `MirrorAdjustModeRepository` | `Settings.Global` (`ro.mb.mirror.adjust.mode`) | то же |
| **Регулировка зеркал** (Android 10) | `MirrorAdjustModeRepository` | `Settings.System` (`mirrorAdjustment`) | `WRITE_SETTINGS` (вкл. в UI Android) + `WRITE_SECURE_SETTINGS` по ADB |

**Порядок выдачи прав (обязательно оба шага):**

1. В настройках Android включите для **TBox Monitor** доступ к **изменению системных настроек**.
2. Выполните ADB:

```
adb shell pm grant vad.dashing.tbox android.permission.WRITE_SECURE_SETTINGS
```

Разрешения объявлены в `AndroidManifest.xml`. Без них плитки показывают состояние, но запись в штатные ключи не проходит. Виджет **«Складывание зеркал»** идет через mbCAN/VHAL и этих прав не требует.

Кратко для пользователя — раздел «Права для отдельных плиток» в руководстве пользователя.

---

## Рендеринг

`DashboardWidgetRenderer` — центральный `when (widget.dataKey)`:

- **Кастомные** ветки: музыка (обычный полный, полноэкранная обложка, квадратный `musicSquareWidget` и «только кнопки» H/V), поездка, режим вождения, HTTP-запрос, климат, сиденья и т.д. У `httpRequestWidget` без иконки (нет PNG или файл не читается): при включённом заголовке на плитке только заголовок, по центру по вертикали, на всю площадь (позиция заголовка не используется); при выключенном заголовке рисуется заглушка `?`. С иконкой — прежняя раскладка заголовок + картинка. Ярлык приложения по-прежнему рисует `?`, если иконки нет. `musicCoverWidget` рисует обложку через `ContentScale.Fit` на всю плитку, поверх неё — опциональный заголовок, исполнитель/трек в одну строку (`mediaShowTrackInfo`, по умолчанию вкл.), кнопки (`mediaControlsHeightPercent`, по умолчанию 15 %) и прогресс; без обложки остаётся фон плитки. У обычного `musicWidget` высота кнопок тоже настраивается (по умолчанию 35 %); виджеты «только кнопки» H/V и square эту настройку не используют. `musicSquareWidget`: две равные по высоте строки (верх: обложка?/play/like?; низ: prev/next), прогресс снизу, без текста трека.
- **`else`** → `DashboardWidgetItem` — универсальная плитка «заголовок + значение» из `TboxDataProvider`.

Источники данных:

| Тип | Откуда значение |
|-----|-----------------|
| Телеметрия TBox | `TboxDataProvider` → `TboxRepository` / `CanDataRepository` |
| mbCAN / VHAL | `UniversalCanRepository` (если `useMbCanVhal` или интерактивный виджет) |
| Составные | `DashboardCompositeTileFlowKeys` |
| Карта привязки к дорогам | `RoadMatchOverlayRepository` → Compose Canvas; без MapKit / сети / Android GPS. Follow: зум по скорости (не по GNSS), тень в центре; перерисовка только при видимом сдвиге кадра (на стоянке дрожание GNSS до 3 м / 2,5° курс не двигает камеру); кнопка-защёлка «по курсу» справа сверху (не меньше 18 dp × `iconScale` плитки, на большой плитке растёт как UNIT; по умолчанию выкл., north-up); вкл. — карта плавно поворачивается по курсу тени, тень чуть ниже центра; засечки курса тени и GNSS в том же повёрнутом кадре). Состояние кнопки хранится на экземпляре плитки (`roadMatchHeadingUp`). Цвета кнопки — inactive/active control colors плитки (по умолчанию active = `#FF2180F3`). Топ-5 кандидатов матчера серым→зелёным, залипшее ребро синим. GNSS-кольцо рисуется, если попадает в кадр, но не двигает зум. Опция **«Показывать камеры и радары»** (`speedCamShowOnMap`, по умолчанию выкл.) — маркеры ближайших точек SpeedCamOnline и полупрозрачные лучи зоны подъезда (look = `DIRECTION+180°`; dirType 1/2 — трапеции, двусторонние — красный+синий; dirType 0 — диск; база из **Геопозиция → Карты, камеры и радары**). F3: «Задать» — north-up, либо тот же поворот «по курсу» (заморозка на входе); панорама, pinch-zoom и кольцо курса в этом кадре; жест курса/панорамы фиксируется на down до отпускания (без перехвата при пересечении кольца); засечка и палец на кольце — географический курс с учётом поворота; «Вставить координаты» / **Поделиться** — lat/lon + snap курса к ближайшему ребру ≤30 м (минимальный поворот, oneway); иначе курс без изменений; «Применить» пишет DR и сбрасывает matcher. Тот же seed без плитки: **Поделиться** из Яндекс.Карт / 2ГИС → TBox Monitor (режимы «Продвинутый» / «Нет фикса»). Кнопки F3 — роль UNIT + scale плитки, цвет текста плитки. Опционально F2b: подложка MapKit |
| Ограничения скорости по картам, камеры и радары | `osmSpeedLimitWidget`: три колонки (камера+дистанция / текущий знак / знак впереди+дистанция); отключённые колонки схлопываются. Текущий: OSM matched-ребро, иначе последний радар в зоне удержания. Впереди: OSM `SpeedLimitLookahead` или камера с лимитом (ближе; при Δ≤50 м — более строгое). Камера: по пути дороги при match, иначе по курсу. Дальность по умолчанию 1000 м. База камер — SpeedCamOnline (`SpeedCamPackManager`, **Геопозиция → Карты, камеры и радары**). Плитка поднимает matcher без коррекции позы (`RoadMatchDemand`) |

При настройке **«Не подключаться к TBox»** пикер скрывает типы из `WidgetsRepository.requiresTboxConnection` (только UDP/CDR); для eligible-плиток по умолчанию включается `useMbCanVhal`. Подробнее: [TBOX_PROXY_RU.md](TBOX_PROXY_RU.md) § «Не подключаться к TBox».

Интерактивные виджеты (климат, сиденья) регистрируют интересы CAN через `UniversalCanRepository.setSourceWidgetKeys` при появлении на видимой панели (`DashboardPanelGridAndFrames`).

Плитки климата из dual-source 1.2.7 (AC, рециркуляция, задний обогрев, SYNC, вентилятор, температура L/R, обдув) снова **только ГУ**: тумблер «Работа через CAN» скрыт, сохранённый `useMbCanVhal=false` читается как HU. Подробнее: [CAN_BACKENDS_RU.md](CAN_BACKENDS_RU.md) §8.

### Сворачивание панели (W-11)

На вкладке «Сворачивание» уровня «Вся панель» можно задать край свайпа (тапом по схеме или чипами), толщину полоски, **толщину зоны касания** (не меньше полоски; расширяется внутрь панели; видимая полоска всегда прижата к внешнему краю), **длину** и **положение** полоски вдоль края **отдельно для свёрнутого и развёрнутого** состояния (проценты края: длина 1–100%, шаг 1%, default 100%; положение — сдвиг от начала края: слева/справа → сверху, сверху/снизу → слева; `offset = min(offset, 100 − length)`; при длине 100% положение не применяется), опцию **«Зона касания по длине полоски»** (default выкл.: зона вдоль края — весь край, короткая полоска только визуальная; вкл.: зона совпадает с длиной и положением полоски текущего состояния; толщина зоны касания не меняется), опции **«Реагировать на одиночные нажатия полоски»** и **«Реагировать на двойные нажатия полоски»** (независимы; при включённых обеих одиночный тап срабатывает после паузы ожидания второго; свайп работает всегда), цвета полоски в свёрнутом и развёрнутом состоянии (light/dark) и авто-сворачивание по одиночному или двойному тапу по плитке (включая внутренние кнопки) с задержкой 0–10 с (только если выбран край сворачивания). В **свёрнутом** состоянии фон панели/плиток не рисуется под полоской: виден только цвет полоски свёрнутого состояния; полностью прозрачный цвет → полоска не видна (зона касания и жесты остаются). Свёрнутое состояние хранится в DataStore (`panel_collapse_states`, map `panelId → bool`) **независимо от темы**. Плавающий overlay при сворачивании сжимается до полоски по толщине, но **вдоль края окно остаётся на всю длину панели** (короткая полоска только рисуется/хит-тестится внутри; окно не сжимается до длины полоски). Жесты полоски обрабатывает единый детектор в `CollapsiblePanelFrame` (`PanelCollapseOverlay.kt`): тап/двойной тап/направленный свайп с одним порогом (touch slop → 24 dp), без «мёртвой зоны» между детекторами. Поля конфига: `collapseStripLengthPercentCollapsed` / `Expanded`, `collapseStripPositionPercentCollapsed` / `Expanded`, `collapseTouchZoneMatchStrip` (defaults сохраняют полное ребро у старых панелей). Максимум строк/столбцов сетки плиток для панелей ГЭ и плавающих — **15** (`DASHBOARD_PANEL_MAX_GRID_DIMENSION`; вкладка «Плитки» по-прежнему до 6).

---

## Как добавить новый виджет (разработчик)

Регистрации **нет** как единого плагина — изменения в **4–6 местах** в зависимости от сложности.

### Случай A: простая плитка «значение с шины»

Пример: новое поле из `CanDataRepository`. Локальные метрики ГУ (как `cpuUsage` /
`freeRamPercent` / `huSocTemperature`)
идут тем же путём: каталог + ветка в `TboxDataProvider` (периодический опрос
`SystemMetricsReader`), без ветки в `DashboardWidgetRenderer`.
Плитка `gasBrakeWidget` — информационная, но с веткой в рендерере: значение газа из
`TboxDataProvider`, красный текст при `brakePedalPressedState == true`.

1. **Ключ** — константа `MY_WIDGET_DATA_KEY = "myWidget"` (в `*Widget.kt` или рядом с доменом).
2. **Строки** — `data_title_my_widget` (+ unit), `widget_desc_my_widget` и, для
   интерактивной плитки, `widget_actions_my_widget` в `res/values/strings.xml` и flavor `en`.
3. **Каталог** — записи в `WidgetsRepository.dataKeyTitlesWidgets` и
   `widgetDescriptions` (`ViewModels.kt`).
4. **Данные** — ветка в `TboxDataProvider.createFlowForKey()`.
5. **Флаги возможностей** — при необходимости `supportsShowUnit`, `supportsValueAccuracy`, `supportsUseMbCanVhal` и т.д.
6. **Рендерер** — обычно **не нужен** (сработает `else` → `DashboardWidgetItem`).
7. **Клик** — только если нужно действие: обработчики в `MainDashboardTab`, `MainScreenDashboardPanel`, `FloatingDashboard`.
8. **Тест** — round-trip в `WidgetConfigCodec*Test`, если добавлены поля конфига.

### Случай B: кастомный UI или интерактив

Дополнительно к шагам A:

1. **`ui/DashboardMyWidget.kt`** — composable `DashboardMyWidgetItem` на базе `DashboardWidgetScaffold`.
2. **Ветка** в `DashboardWidgetRenderer.when`.
3. **`WidgetTypeSections`** — явная секция для `dataKey` (иначе `WidgetTypeSectionsTest` упадёт; ключ не появится в аккордеоне типов).
4. **Поля конфига** — расширить `FloatingDashboardWidgetConfig`, `WidgetConfigCodec`, `WidgetSelectionDialogState`, `applyWidgetSelectionChanges()` (только если нужны новые поля).
5. **mbCAN** — при необходимости ключ в `WidgetsRepository.supportsUseMbCanVhal` и сигналы в `MbCanSignal`.
6. **Цвета контролов** — при active/inactive UI добавить ключ в `controlAppearanceKindForDataKey`.

### Случай C: сторонний App Widget

Отдельный код UI не нужен. Пользователь выбирает тип «Сторонний виджет» → `WidgetPickerActivity`.

---

## Индикаторы на плитках

**Настройки** → **«Настройки виджетов для Overlays»**:

| Индикатор | Цвета |
|-----------|--------|
| **TBox** | Красный — нет службы; жёлтый — нет связи с TBox; зелёный — OK |
| **Геопозиция** | Красный — нет фикса; жёлтый — расхождение скоростей; зелёный — OK |

Плитка `mockLocationModeWidget` (**«Режим подмены геопозиции»**): одиночный тап циклирует `0` выкл → `1` прямой → `2` при потере → `3` по инерции → `0`. Режим меню **«Нет фикса»** в цикл не входит.

Плитка `gnssDebugWidget` (**«Отладка GNSS»**): две текстовые кнопки в ряд (как dual seat heat/vent). **GNSS ON/OFF** — симуляция потери источника (`SimulatedLocationSourceLoss`, как в меню «Геопозиция»); **LOG ON/OFF** — запись гео-журнала отладки. Активное состояние подсвечивается цветом NOR (`WidgetActiveColors.Primary`). Заголовок отключаемый/изменяемый, по умолчанию «Отладка GNSS».

Плитки `wifiToggleWidget` и `bluetoothToggleWidget` (раздел «Геопозиция и сеть»): одиночный тап включает Wi-Fi или переключает Bluetooth. Выключение Wi-Fi — второе нажатие в течение 4 секунд, иначе случайный тап оборвёт ADB по сети. Три состояния различаются формой иконки: выключено (перечёркнутый значок), включено без подключения, подключено. У Wi-Fi «включено без сети» — дуги без нижней точки, уровень 0 — дуги с залитой точкой, дальше уровень 1–4. Пока идёт переключение, повторные нажатия не выполняются, плитка показывает фактическое состояние системы. Вид `Climate`, как у AVH. Иконки каталога: `dashboard.wifi.off` / `on` / `level_0`…`level_4`, `dashboard.bluetooth.off` / `on` / `connected`. Включение Wi-Fi может погасить точку доступа ГУ. Выключение Wi-Fi обрывает ADB по сети.

На панели можно включить **индикатор отключения TBox** (полоска/маркер на всей панели).

---

## Связь с темами

Экспорт `.tboxtheme` включает:

- `mainScreen` — все панели главного экрана с плитками;
- `floatingPanels` — все плавающие панели.

См. [Themes.md](Themes.md).

---

## Связанные файлы

| Область | Файлы |
|---------|--------|
| Модель и каталог | `Settings.kt`, `ViewModels.kt` (`WidgetsRepository`), `WidgetConfigCodec.kt` |
| Рендер | `ui/DashboardWidgetRenderer.kt`, `ui/DataProvider.kt`, `ui/Dashboard*.kt` |
| Вкладка «Плитки» | `ui/DashboardTab.kt` |
| Главный экран | `ui/MainScreenPagePanels.kt`, `ui/MainScreenDashboardPanel.kt` |
| Floating | `FloatingOverlayController.kt`, `ui/FloatingDashboard.kt` |
| Диалоги | `ui/WidgetSelectionDialogShared.kt`, `WidgetPickerActivity.kt` |
| Сохранение | `SettingsViewModels.kt` |

---

## См. также

### Режим вождения

- `driveModeWidget` — кнопка с одним целевым режимом (`selectedDriveMode`); тап всегда включает этот режим.
- `driveModeCycleWidget` — показывает текущий режим авто; тап включает следующий из списка `selectedDriveModes` (порядок как в `DRIVE_MODE_WIDGET_OPTIONS`). В настройках плитки — галочки; обычные режимы и `(6DCT)` взаимоисключающие; минимум одна галочка. По умолчанию ECO / NOR / SPT. Текущий режим читается из CAN-свойства выбранного семейства (`VEHICLE_DRIVEMODE` или `VEHICLE_DRIVEMODE_6DCT_WET`) через `resolveDriveModeCycleCurrentRaw` — не через theme-key, который предпочитает стандартный сигнал.

### Компаньон (USB)

Плитки `espConnected`, `espGpioIn0…3`, `espRelay0…1`, `espBleRelay`. Для GPIO- и BLE-реле в настройках плитки: **режим кнопки** (одиночный тап — импульс 500 мс; двойной — вкл/выкл) или **режим реле** (одиночный тап — вкл/выкл; по умолчанию). В каталоге добавления — один тип BLE-реле (`espBleRelay`); старые ключи `espBleRelay0`/`espBleRelay1` остаются алиасами (темы/панели), но в списке «добавить плитку» не дублируются. Плитка BLE-реле хранит id сопряжённой платы и канал 1–8 (канал 1 — бит 0 маски, единственная катушка текущей прошивки X1). Пустой id не подставляется из места в списке: после «Забыть» плитка не переезжает на другую плату. Состояние читается по паре (id, канал); пока нет отчёта `relayDev`, на плитке «—», а не «выкл». Сигналы автоматизаций `esp_ble_relay_0`/`esp_ble_relay_1` и действия `esp_ble_relay_set`/`toggle`/`pulse` без изменений. Источник геопозиции (TBox / Компаньон / Android) выбирается на вкладке «Геопозиция» (и в настройках); при источнике «Компаньон» координаты UM980 питают те же ключи `latitude` / `locWidget` и т.д. Подробнее: [ESP32_COMPANION_RU.md](ESP32_COMPANION_RU.md), [ESP32_RELAY_PLAN_RU.md](ESP32_RELAY_PLAN_RU.md).

- [TBOX_PROXY_RU.md](TBOX_PROXY_RU.md) — данные TBox для плиток
- [CAN_BACKENDS_RU.md](CAN_BACKENDS_RU.md) — mbCAN/VHAL и `useMbCanVhal`
- [Themes.md](Themes.md) — перенос панелей в `.tboxtheme`
- [Trips.md](Trips.md) — виджеты поездок
- [ESP32_COMPANION_RU.md](ESP32_COMPANION_RU.md) — USB-компаньон ESP32-S3
- [ESP32_COMPANION_FLASH_PC_RU.md](ESP32_COMPANION_FLASH_PC_RU.md) — прошивка компаньона с ПК
