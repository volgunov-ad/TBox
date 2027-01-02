# AGENTS.md

## Cursor Cloud specific instructions

This is an Android application (**TBox Monitor** for Jetour Dashing, v1.1.9). There is no server backend, web frontend, or external database — a multi-module Gradle project; Monitor itself is `:app` (see [Gradle modules of Monitor](#gradle-modules-of-monitor) below). Vehicle data comes from the TBox module (UDP via **tbox-proxy**) and from the head unit CAN stack (**mbCAN** on Android 9 or **VHAL** on Android 10).

> **Naming:** «Android 10» in this project means the Adayo/VHAL HU product line. Stock factory UI may show `Build.VERSION.RELEASE` as 10 while the platform API level remains 28 — see [docs/CAN_BACKENDS_RU.md](docs/CAN_BACKENDS_RU.md).

### Gradle modules of Monitor

| Module | What it holds | Used by |
|--------|---------------|---------|
| `:app` | Monitor itself: service, repositories, Compose UI | — |
| `:monitor-api` | Types without UI that `:app` and shared code both need: `HeadUnitCanMode`, `Wheels`, theme color defaults, font and text size presets, widget keys (`*WidgetKeys.kt`). Sources in `monitor-api/src/main/java` | `:app`, `:monitor-shared` (re-exports it) |
| `:monitor-shared` | Compiles the whole `shared/` tree except `shared/rootsvc/` once: `shared/src`, `shared/localaccess`, `shared/daynight`, `shared/mailru`. Has no sources of its own | `:app`, `:phone`, `:store`, `:voice`, `:mqtt`, `:camd` |
| `:monitor-can` | Vehicle CAN layer extracted from `:app`: mbCAN, VHAL, vendor JNI stubs, wheel-pulse odometer, CAN automation. No UI; app-owned logging, telemetry, hard keys and marks enter through `CanRuntime` sinks installed in `TboxApplication.onCreate`. Sources in `monitor-can/src/main/java` | `:app` |

Sources stay under `shared/…`. A consumer adds `implementation(project(":monitor-shared"))`; do not add `shared/` folders through `java.srcDir`, the same classes would be compiled twice. `:monitor-api` must not depend on `:app`, its `R` or its `BuildConfig` (that is why `RuEn` and `LeftMenuLayout` stay in `:app`). Both libraries use `minSdk` 26 because of `:phone`. `:monitor-can` must not depend on `:app` either — app-owned behaviour reaches it only through `CanRuntime`; it uses `minSdk` 28.

### Key subsystems

| Area | Code (main) | Domain docs |
|------|-------------|-------------|
| **Trips** | `trip/` (`TripRepository`, `TripRules`, `TripFuelAccounting`), `BackgroundService`, `UiTripsTab` | [docs/Trips.md](docs/Trips.md) |
| **Refuels & fuel calibration** | `fuel/`, `fuellevelcalibration/`, `utils/CanFramesProcess.kt` | [docs/fuel-refuels-calibration.md](docs/fuel-refuels-calibration.md) |
| **Themes** (`.tboxtheme`) | `Theme*.kt`, `DriveModeThemeWatcher`, `ui/ThemesTabContent.kt` | [docs/Themes.md](docs/Themes.md) |
| **CAN backends** | `mbcan/UniversalCanRepository.kt`, `HeadUnitCanMode.kt` | [docs/CAN_BACKENDS_RU.md](docs/CAN_BACKENDS_RU.md), [docs/MBCAN_VHAL_PARAMETERS_RU.md](docs/MBCAN_VHAL_PARAMETERS_RU.md) |
| **Stock A9 apps** | (firmware reference) | [docs/STOCK_APPS_ANDROID9_MBCAN_RU.md](docs/STOCK_APPS_ANDROID9_MBCAN_RU.md) |
| **A9 launcher app window** | (firmware: `com.wt.launcher3` 2.1.0.ov) | [docs/LAUNCHER_A9_APP_WINDOW_RU.md](docs/LAUNCHER_A9_APP_WINDOW_RU.md) — `start_activity` chooses display 0 vs `normal_app_display_name`; card grid `card_Ш_В` / `resizeTask` is not fullscreen; wrapper must forward `onLaunchVirtualActivity` |
| **A9 SystemUI off (floating Home button, shade)** | `tools/blank_wallpaper/` (standalone `BlankWallpaper.apk`), `:rootsvc` / `tools/dcl_install`, `tools/hu_perf/hu_boot_markers.ps1` | [docs/SYSTEMUI_A9_DISABLE_RU.md](docs/SYSTEMUI_A9_DISABLE_RU.md) — `pm hide com.android.systemui` (not `disable-user`) removes both; the 30 s boot delay is WMS `BOOT TIMEOUT` waiting for a wallpaper window (stock `ImageWallpaper` lives in SystemUI), fixed by a `directBootAware` blank live wallpaper set via the stock livepicker; floating button alone: `appops … SYSTEM_ALERT_WINDOW ignore`; hidden SystemUI also leaves vold in "secure keyguard", so NTFS/exFAT sticks are not scanned until DCL 0.8.2+ or rootsvc/`dcl_install` boot fix calls `setLockScreenShown(false)`; user steps in `tools/blank_wallpaper/ИНСТРУКЦИЯ.md` and `tools/dcl_install/ИНСТРУКЦИЯ.md` |
| **Stock A10 apps** | (firmware reference) | [docs/STOCK_APPS_ANDROID10_VHAL_RU.md](docs/STOCK_APPS_ANDROID10_VHAL_RU.md) |
| **A10 launcher window (ActivityView), AA/CarPlay in window** | `AdayoStockAppWindow.kt` (TBox side) | [docs/LAUNCHER_WINDOW_AA_CARPLAY_RU.md](docs/LAUNCHER_WINDOW_AA_CARPLAY_RU.md) — hardcoded 1327×865/1920×1080, `LAUNCH_APP` / `SourceType` / `com.adayo.launcher.FULLSCREEN` intents, AA/CarPlay touch & bars diagnosis, no-patch fullscreen fix, APK patch plan |
| **HU devices (A9/A10)** | `adb/HuReboot` (+ `HuRebootAdb`), `cacerts/`, `adb/LocalhostAdbSession` | [docs/HEAD_UNITS_DEVICE_NOTES_RU.md](docs/HEAD_UNITS_DEVICE_NOTES_RU.md) — profiles, root, boot, CPU load, eMMC/GPT layout, HU reboot (A9: rootsvc soft → mbCAN; backupAll before reboot). Wi-Fi/Bluetooth ordinary-app probe 24.12.2026: [docs/HEAD_UNITS_WIFI_BLUETOOTH_RU.md](docs/HEAD_UNITS_WIFI_BLUETOOTH_RU.md) |
| **HU USB audio (A10)** | `huaudio/` (`HuUsbAudioPolicyCodec`, `HuUsbAudioPolicyClient`), `ui/HuUsbAudioSettingsCard.kt`; permanent one-shot app `:usbaudio` | [docs/USB_AUDIO_A10_RU.md](docs/USB_AUDIO_A10_RU.md) — hub workaround for kernel FS-enum bug; TBox Monitor keeps the temporary bind-overlay variant with boot auto-apply; the permanent `/system` write with the eMMC write-protect dance (vendor file name removed, fallback config) lives in `:usbaudio`, mirroring `:dataresize` |
| **Phone app link (companion BLE / direct RFCOMM)** | `shared/.../phoneble/` (`PhoneBleCodec`, `PhoneDirectWire`), `phoneble/PhoneDirectHost`, `PhoneDirectServer`, `ui/PhoneDirectSettingsSection.kt`; phone side `:phone` (`PhoneLink.kt` (`PhoneLinkRouter`), `PhoneRadio`, `PhoneDirectLink`) | [docs/PHONE_COMPANION_BLE_PLAN_RU.md](docs/PHONE_COMPANION_BLE_PLAN_RU.md) §8 — A9 BLE advertising crashes the BT stack, so the direct path is RFCOMM with own UUID (SPP 0x1101 is nForeTek's); HU stores direct-path keys; phone path Auto / Direct / Companion |
| **Heading sources (DR) / phone location** | `location/MockHeadingSource`, `YawIntegrator`, `SteerHeadingIntegrator`, `drsensor/`, `vehicle/WheelPulseOdometer` | [docs/HEADING_SOURCES_PLAN_RU.md](docs/HEADING_SOURCES_PLAN_RU.md) — plan: A10 has no working gyro (no Navi DR service, ASM330 HAL activate EPERM, VHAL INS silent); new heading options from CAN wheel pulses, phone gyro, phone compass; phone as location source over direct RFCOMM |
| **Raw decode formulas** | `CanFramesProcess`, `BackgroundService.ans*`, `Android10VhalRepository`, `HvacClimateDomain` | [docs/RAW_VALUE_FORMULAS_RU.md](docs/RAW_VALUE_FORMULAS_RU.md) |
| **ESP32 climate panel** | `firmware/esp32-climate-display/` | [firmware/esp32-climate-display/README.md](firmware/esp32-climate-display/README.md), HU TX fingerprints [docs/HU_CAN_TX_COMMAND_FINGERPRINTS_RU.md](docs/HU_CAN_TX_COMMAND_FINGERPRINTS_RU.md), MCU TX map [docs/GU_MCU/CAN_TX_ENCODE_V097_RU.md](docs/GU_MCU/CAN_TX_ENCODE_V097_RU.md) |
| **TBox / network** | `TboxRepository`, `BackgroundService`, `TboxProtocol` | [docs/TBOX_PROXY_RU.md](docs/TBOX_PROXY_RU.md) (UDP; оболочка TBox с ПК через JDWP уже запущенного Monitor на ГУ; модем — USIM, eUICC/eSIM в прошивке нет), [docs/USER_GUIDE_RU.md](docs/USER_GUIDE_RU.md), cloud FOTA MQTT [docs/TBOX_FOTA_MQTT_RU.md](docs/TBOX_FOTA_MQTT_RU.md) |
| **Remote control (LOCK/ENGINE via VP)** | `uda/UdaProtocol.kt` (`CrtVctrlProtocol`), `BackgroundService.crtCmd` | [docs/TBOX_REMOTE_CONTROL_RU.md](docs/TBOX_REMOTE_CONTROL_RU.md) — VP (`TBOX_VP.bin`) switches on **its own** type table (`0x00` ENGINE, `0x02` LOCK), param at `frame[9]` (`FUN_0009dfc6` copies from `0xfebf6789`; byte 1 is only echoed in the result); APP types `0x14`/`0x20` never reach MCU; gate = NM → voltage → keystate (`FUN_0001a142(0x6b)`): reading `1` skips Remote Mode and goes to EXEC (parked car / TSP); any other reading requires DID `0x220` ∈ {1,2} (`0x232` only in the other `6F7E…` VP image — see §4.2); Ghidra V850 scripts in `%TEMP%\rufp\ghidra_scripts`, project `%TEMP%\rufp\ghidra_proj\TBoxVp`; whole-image purpose, why the running flash cannot be read back, and the direct DAS UART (COM21, 115200, identity reply only): [docs/TBOX_VP_FIRMWARE_RU.md](docs/TBOX_VP_FIRMWARE_RU.md) §10; which of the three CAN buses each VCTRL command hits: [docs/TBOX_VCTRL_CAN_BUSES_RU.md](docs/TBOX_VCTRL_CAN_BUSES_RU.md) |
| **Dashboard / widgets** | `ui/Dashboard*.kt`, `WidgetConfigCodec.kt` | [docs/PANELS_AND_WIDGETS_RU.md](docs/PANELS_AND_WIDGETS_RU.md) |
| **Floating screens** | `FloatingScreen*.kt`, `ScreenSource.kt`, `ui/FloatingScreen*.kt`, `automation/AutomationFloatingScreenAction.kt` | [docs/PANELS_AND_WIDGETS_RU.md](docs/PANELS_AND_WIDGETS_RU.md) §4, [docs/Themes.md](docs/Themes.md) — five fixed overlay screens (`floating-screen-1..5`) with their own copy of main-screen settings; `MainScreen` and its settings read only through `ScreenSource`; code that scans tiles uses `allScreenPanelsFlow`; no auto-hide on reverse or app launch |
| **HU radio widget** | `radio/RadioPlayer.kt`, A9 `radio/A9MbCanRadio.kt` (mbCAN), A10 `IAdayoDAB` | [docs/RADIO_CONTROL_STOCK_APPS_RU.md](docs/RADIO_CONTROL_STOCK_APPS_RU.md) — A9 on/off is the audio source (RADIO/MEDIA), seek is `canRadioSet`; no frequency readback; do not bind `com.tinnove.radioservice` (it crashes in `WtAudio` on the car) |
| **New Year greeting** | `newyear/` (`NewYearGreetingPolicy`, `NewYearGreetingRunner`, `NewYearGreetingOverlayController`), `tools/gen_new_year_sounds.py` → `res/raw/new_year_*.wav` | [docs/PANELS_AND_WIDGETS_RU.md](docs/PANELS_AND_WIDGETS_RU.md) — 1–10 January, once a year; any code that adds a fullscreen or panel window calls `ensureOnTop()` |
| **ELM327 / OBD** | `obd/`, `ui/Elm327TabContent.kt`, `ui/DashboardObdMetricWidget.kt` | [docs/OBD_ELM327_RU.md](docs/OBD_ELM327_RU.md) |
| **Boot / autostart** | `BootCompleteReceiver`, `MainScreenBootOpen.kt`, `BackgroundService` | [docs/BOOT_AUTOSTART_DEVICE_RU.md](docs/BOOT_AUTOSTART_DEVICE_RU.md) |
| **Wi-Fi SoftAP → ESP32 router** | (firmware research, `app_process` helper) | [docs/WIFI_SOFTAP_ESP32_ROUTER_RU.md](docs/WIFI_SOFTAP_ESP32_ROUTER_RU.md) (A9), [docs/WIFI_SOFTAP_A10_RU.md](docs/WIFI_SOFTAP_A10_RU.md) (A10) |
| **A9 camera preview (AIS)** | `:camview` (processed `*_sharecamera`); `:camd` (clean qcarcam window) | [docs/CAMERAS_A9_RU.md](docs/CAMERAS_A9_RU.md) — `ais_server` sockets, qcarcam XML windows, root-only connect, inputs 0/1/3/4/5/8/9 |
| **A10 surround-view test** | `:camda10` (`AtcAvm`, `MainActivity`) | test app; reflective `com.autochips.atcavm.ATCAVM`; stock AVM is not stopped; not in Store until an A10 car run |
| **A9 shared root service** | `:rootsvc` (watchdog APK + `app_process` daemon); client `:rootclient` / `shared/rootsvc/` | [docs/ROOT_SERVICE_A9_RU.md](docs/ROOT_SERVICE_A9_RU.md) — abstract socket `vad.dashing.rootsvc`, JSON v1, mb_daemon channel lock, A9 only in v1 |

Trips and refuels are tightly coupled: filtered fuel % and calibrated liters are computed **only during an active trip** (`CanFramesProcess` gate); refuel records are created inside `BackgroundService.applyActiveTripFuelStep`.

### Environment

- **JDK**: OpenJDK 21 (system-installed); compatible with AGP 8.11.x
- **Android SDK**: Installed at `/opt/android-sdk` (set via `ANDROID_HOME` in `~/.bashrc` and `local.properties`)
- **Gradle**: 8.13 via wrapper (`./gradlew`)
- **Python** (optional, for `tools/`): `pip install -r requirements.txt` (`openpyxl`, `tqdm`)

### Build commands

Build commands use the Gradle wrapper. Two product flavors exist: `ru` (Russian) and `en` (English). See `README.md` for the full list.

```
./gradlew :app:assembleRuDebug    # Russian debug APK
./gradlew :app:assembleEnDebug    # English debug APK
./gradlew :app:assembleRuRelease  # Russian release APK
./gradlew :app:assembleEnRelease  # English release APK
```

Debug and release APKs are signed with the repo keystore `keystore/debug.keystore` (the machine `~/.android/debug.keystore` from 2025-03-22). Cloud and local builds share this signature, so a cloud APK installs over an existing HU install. Do not replace this file.

The shared script `gradle/apk-release.gradle` sets that keystore and the APK file name for every application module. Only Monitor keeps the `tbox-` prefix (`tbox-monitor-<version>-<ru|en>-<type>.apk`). Other modules are `<module>-<version>-<type>.apk` (`store-…`, `camd-…`, `mqtt-…`). Each app has its own `Changelog.dm`; `python tools/check_app_versions.py` checks that the top header matches `versionName` and that every application module in `settings.gradle.kts` is listed in `tools/app_releases.py` with its `apkSlug`; `--base origin/preRelease` also fails when `versionCode` goes down or `versionName` changes without a higher `versionCode`. ESP32 firmwares (`firmware/esp32-companion`, `esp32-climate-display`, `esp32-relay`) keep `Changelog.dm` next to the project; the version `#define` must match the top block (`python tools/check_fw_versions.py`, catalog `tools/fw_releases.py`). The **App versions** workflow (`.github/workflows/app-versions.yml`) runs both checkers with the tool tests on pull requests to `preRelease`/`master` and on push to `preRelease`. One release build, copied outside the repo: `python tools/build_app_release.py --module <name> --output-dir <dir>`. Unqualified `assembleRuRelease` also matches `:store`.

### Testing

- **Unit tests**: `./gradlew testRuDebugUnitTest` (or `testEnDebugUnitTest`) — **~180 tests** in 44 suites covering trips, refuels, fuel calibration, themes, widgets, and related logic. All run in the cloud VM without a device.
- **Instrumented tests**: Require an Android device/emulator (API 28+) — not available in this cloud environment.
- When changing trip/refuel/fuel logic, prefer extending existing tests under `app/src/test/java/vad/dashing/tbox/` (e.g. `TripRepository*Test`, `TripFuelAccountingTest`, `RefuelRepositoryTest`, `FuelCalibrationJsonTest`, `Theme*Test`).

### Lint

- `./gradlew lintRuDebug` (or `lintEnDebug`) — must pass with zero errors; warnings (mostly `UnusedResources`) are tolerated. Lint and `:app` Kotlin compile use the heaps from `gradle.properties`: Gradle 6 GiB and the Kotlin daemon 4 GiB (3 GiB is enough for one compile; `appKotlinCompileSlot` in `app/build.gradle.kts` stops two `:app` variants from compiling side by side, which would need twice as much). A stale daemon started with less memory fails with `OutOfMemoryError` / GC overhead (run `./gradlew --stop`, then rebuild). `tools/build_ota_release.py` raises the Gradle daemon to 8 GiB, passes the Kotlin heap as `-Pkotlin.daemon.jvmargs` (a `-D` flag does not override `gradle.properties`), and stops daemons before assemble.
- **Kotlin heap blow-up:** do not write long `if / else if` chains that repeat `x?.field == …` over the same nullable value. Kotlin 2.0 data flow analysis doubles its state on every branch: ~30 branches in the tile click handlers took about 5 GiB. Make the value non-null first (`?: default`, early return) or switch over one local key.

### Tools

- `tools/can_log_to_xlsx.py` — converts app CAN export (`.txt`) to Excel using the same decode rules as `CanFramesProcess.kt`. Requires Python deps from `requirements.txt`.
- `tools/app_log_mbcan_to_xlsx.py` — converts app / deep-diagnostic journals (`tbox_app_log_*.txt`) to Excel timeline of `MBCAN_TMP` / `CANDIAG_MBCAN` / `CANDIAG_VHAL` / optional `TripFuel` events, with known/unknown cfg ids vs `MbCanKnownVehiclePropertyId`. Same deps as `can_log_to_xlsx.py`.
- `tools/geo_debug_analyze.py` — summarizes geo-debug logs (`tbox_geo_debug_*.txt`): truth-loss windows, shadow/hardResync, reverse PRND, online yaw calib, session `integ.*` (CAN path / gyro / steer), rough `k_speed`, left/right turn scale. Stdlib only.
- `tools/osm_to_tboxroads.py` — GeoJSON / Overpass JSON / exact `--fetch-overpass-area` / synthetic → `.tboxroads` v1. Stdlib only; see `docs/TBOXROADS_FORMAT_RU.md`.
- `tools/build_road_map_packs.py` — build whole RU/BY regions into the synced `release/maps` Yandex Disk folder and refresh remote/bundled catalogs. See `docs/ROAD_MAPS_HOSTING_RU.md`.
- `tools/hu_perf/` — HU startup / CPU / window-switch benchmark over ADB (reboot, logs, `/proc/stat` sampling, `am start -W` + BACK cycles, `gfxinfo`) and side-by-side summary (`hu_perf_analyze.py`, stdlib). Used for before/after `cmd package compile -m speed`. Method and A9 results: [docs/HU_PERF_TESTS_RU.md](docs/HU_PERF_TESTS_RU.md). `hu_boot_markers.ps1` — one reboot with boot markers (`enable_screen`, `sf_stop_bootanim`, launcher/TBox process start, `BOOT TIMEOUT`) in seconds from kernel start; used for the SystemUI-off A/B in [docs/SYSTEMUI_A9_DISABLE_RU.md](docs/SYSTEMUI_A9_DISABLE_RU.md). `hu_proc_cpu.ps1` (+ on-device `hu_proc_cpu.sh`) — per-process snapshot from `/proc/<pid>/stat` (start time, cumulative CPU, RSS); `hu_boot_ab.ps1` — one A/B boot run: reboot, snapshots at 45/120 s, `MemAvailable`, boot markers, `am_proc_start` reasons and the `BOOT_COMPLETED` receiver queue. Stock-package A/B on A9: [docs/BOOT_AUTOSTART_DEVICE_RU.md](docs/BOOT_AUTOSTART_DEVICE_RU.md) §5. `hu_mb_daemon_bench.ps1` (+ on-device `hu_mb_daemon_bench.sh`) — A9 `mb_daemon` semantics over LAN ADB (arm latency, autorun delete/poll/rearm, `/sdcard` rename, two-writer race; `-Boot` for first arm + Accessibility bind); runbook [`tools/hu_perf/ИНСТРУКЦИЯ_MB_DAEMON.md`](tools/hu_perf/ИНСТРУКЦИЯ_MB_DAEMON.md), [docs/HU_PERF_TESTS_RU.md](docs/HU_PERF_TESTS_RU.md) §4.
- `tools/blank_wallpaper/` (`build.ps1`, `BlankWallpaper.apk`, `ИНСТРУКЦИЯ.md`) — Gradle-free build (aapt2 + javac + d8 + apksigner, repo keystore) of the `directBootAware` blank live wallpaper `vad.dashing.blankwallpaper` that keeps A9 boot fast with SystemUI hidden. The committed APK is the bench-tested binary. See [docs/SYSTEMUI_A9_DISABLE_RU.md](docs/SYSTEMUI_A9_DISABLE_RU.md).
- `tools/dcl_install/` (`build.ps1` / `build.sh`, `DclInstall.apk`, `ИНСТРУКЦИЯ.md`) — Gradle-free on-HU installer `vad.dashing.dclinstall` for A9: installs a chosen DCL APK, grants its special permissions, hides `com.wt.launcher3` (`pm enable` then `pm hide`), optionally hides SystemUI (on by default), installs/ensures shared root watchdog `vad.dashing.rootsvc` from assets (storage + accessibility), uninstalls leftover `vad.dashing.usbmount`, sets its own directBootAware wallpaper (bundled picture, black, or a user image in device-protected storage), and optionally hides iottube, iFlytek, `com.mengbo.speechclient`, the electronic manual, and the stock Bluetooth dialer `com.autopai.car.dialer` (dialer checkbox off by default, `pm hide`). Always hides `android.car.usb.handler` too: with a stick attached at boot its `UsbHostManagementActivity` opens on top of DCL HOME and never closes — the black screen at DCL launch (logcat 2026-11-15). Root: prefer rootsvc (`script.run` / typed boot commands); long scripts and fallback use `MbDaemonChannel` (§3.4). Dealer mode does **not** hide or disable rootsvc. While `/sdcard/dcl_dealer.flag` exists, `BootReceiver` skips boot fixups. Boot unlock (old launcher + hidden SystemUI) goes through rootsvc `usb.unlock` or fallback `UnlockUsb`. Reboots at the end. JDK-only script tests: `bash tools/dcl_install/test.sh`. See [docs/SYSTEMUI_A9_DISABLE_RU.md](docs/SYSTEMUI_A9_DISABLE_RU.md), [docs/ROOT_SERVICE_A9_RU.md](docs/ROOT_SERVICE_A9_RU.md).
- `tools/dclwm/` (`build.ps1`, `dclwm.dex`, `src/`) — root window helper for the DCL launcher on A9. `mb_daemon` starts `app_process`; DCL sends `LIST` / `RESIZE` / `MINIMIZE` / `DISMISS` on the abstract socket `dclwm`. See [docs/DCL_WINDOW_HELPER_RU.md](docs/DCL_WINDOW_HELPER_RU.md).
- `tools/hu_rescue/` (`Запуск.cmd`, `Проверка без записи.cmd`, `start.ps1`, `hu_rescue.ps1`, `ИНСТРУКЦИЯ.md`, `gpt_2026-10-20/`, `gpt_2026-10-14/`, `platform-tools/`) — A10 HU recovery over the debug UART (Windows PowerShell 5.1, auto-detects CP210x/CH340/CH9102/FT232/PL2303 at 921600): boot-stage watcher, diagnostics, ADB/Wi-Fi/USB recovery, LK fastboot, GPT repair (move `userdata`, rebuild one copy from the other, reference tables from 20.10 and 14.10 dumps), partition write from a USB stick, `-DryRun`. GPT is rebuilt from the tables on disk, as in `:dataresize`. See [tools/hu_rescue/ИНСТРУКЦИЯ.md](tools/hu_rescue/ИНСТРУКЦИЯ.md) and [docs/HEAD_UNITS_DEVICE_NOTES_RU.md](docs/HEAD_UNITS_DEVICE_NOTES_RU.md) §2.1, §6.4–6.5.
- `tools/winpatch/` (`build_p6.py`, `src/`, `patches/`, `certs/`, `scripts/`) — reproducible builder, Java helper sources (`AAWindowPatch.java`, `WindowSurface.java`), smali overlays, and AOSP platform test-key certificates for the patched `AndroidAuto_p6.apk` and `CarPlayView_p6.apk` bundled in `:winpatch`. See [docs/LAUNCHER_WINDOW_AA_CARPLAY_RU.md](docs/LAUNCHER_WINDOW_AA_CARPLAY_RU.md) §7.8, §8.
- `tools/tbox_external_api_pair.py` — pair with External HTTP API and smoke-check (`/v1/health`, catalog+`voiceAliasesRu`, signals, automations, safe `actions/invoke`, automations/run probe). Stdlib only. Default host `192.168.1.128:8765`. Optional `--run-automation <id|name>` for real RunNow. Manual token: Settings → API → «Создать токен», then put `accessToken` into `~/.tbox_external_api_token.json` and use `--check-only`. See [docs/EXTERNAL_API_USER_GUIDE_RU.md](docs/EXTERNAL_API_USER_GUIDE_RU.md).
- `tools/tbox_crt_did_probe.py` — read 16-bit DIDs from the TBox CRT module over UDP (read-only GetDid cmd `0x47`, frames built like `TboxProtocol.fillHeader`/`xorSum`). Stdlib only. Default `192.168.225.1:50047`; default DIDs `0x220` (Remote Mode gate in the car's VP image), `0x232` (same flag in the other `6F7E…` image, kept for cross-check), `0x33`, `0xE6`, `0x233`, `0x234`, or `--did <hex>`. Needs a network path to the TBox (HU usb0 / RNDIS on the PC); with the bench TBox in `PID_7252` (CDC ECM) there is none from a Windows PC. See [docs/TBOX_REMOTE_CONTROL_RU.md](docs/TBOX_REMOTE_CONTROL_RU.md) §4.1.
- `tools/vp_did_map.py` — map VP DIDs to the CAN frames of the TBox private bus straight from `TBOX_VP.bin` (`--image`): DID → frame index → CAN-ID, byte/bit position, length; `--did 220`, `--frame 4d`, `--dump-frames`, `--dump-dids`. Finds the three ROM tables by structure (DID records `0x48` B, frame records `0x68` B, 0-terminated DID lists); in the car's `21DA…` image (`JX65_CL` 2022) DID `0x220` = byte 0 bits 4–5 of frame `0x4d` = CAN-ID `0xBF`; in the 2025 `JX65_EX` image (`uds_core_file-*.mot` S-record, assembled to `.bin`, ROM address = file offset + `0x10000` → pass `--base 0x10000`) `0x220` = byte 7 bits 6–10 of frame `0x50` = CAN-ID `0xB3` — the binding is firmware-specific, re-run the tool on the image of the actual block. FF8 at frame `+0x24` is a search hint only (frames `0x1a`/`0x33` of `JX65_EX` carry other data there). Stdlib only, read-only; tests `python tools/test_vp_did_map.py` (synthetic image, incl. frames without FF8 and `--base`). See [docs/TBOX_REMOTE_CONTROL_RU.md](docs/TBOX_REMOTE_CONTROL_RU.md) §4.1.
- `tools/tbox_hu_shell/` (`Запуск.cmd`, `start.ps1`, `JdiUsb3.java`, [ИНСТРУКЦИЯ.md](tools/tbox_hu_shell/ИНСТРУКЦИЯ.md)) — TBox shell from the PC through the HU: JDWP-attach to the live TBox Monitor process (`adb forward tcp:8700 jdwp:<pid>`), JDI client invokes the running `AdbRepository.INSTANCE` (breakpoint on `Handler.dispatchMessage` — plain `vm.suspend()`/`thread.suspend()` fail with `IncompatibleThreadStateException`), auto-resets the repo `ERROR` phase via `disconnect()`, `connectUsb` to the Neoway (vendorId 10569) and runs stdin commands on the TBox (OpenWrt, uid=0), one per line, each ending with a unique `] M<N>_DONE` marker compared **after** stripping the console `[HH:mm:ss] ` prefix (exact match; `endsWith` eats the command echo). Detects which adb server binary owns the forward port (two servers coexist on Windows). Used 12.12.2026 to read the car unit's `yds_app_stm.conf` (pdid, versions, prod FOTA host `10.2.3.193:10174`): [docs/TBOX_PROXY_RU.md](docs/TBOX_PROXY_RU.md) §«Оболочка TBox с ПК», [docs/TBOX_FOTA_MQTT_RU.md](docs/TBOX_FOTA_MQTT_RU.md) §3.2.

### Voice APK (`:voice`)

Separate app **VAD Voice** (`vad.dashing.voice`). Plan: [docs/VOICE_APK_RU.md](docs/VOICE_APK_RU.md).

Piper TTS + Vosk STT models are **not** in git. `assemble*` downloads them via Gradle (no Python):

```
./gradlew :voice:fetchTtsModel :voice:fetchSttModel   # optional manual
./gradlew :voice:assembleDebug
./gradlew :voice:assembleRelease
./gradlew :voice:testDebugUnitTest
```

APK ships Irina RU int8 + vosk-model-small-ru (~45 MB); only `armeabi-v7a` / `arm64-v8a`.

### MQTT APK (`:mqtt`)

Separate app **TBox MQTT** (`vad.dashing.mqtt`): External API → user MQTT broker and optional Home Assistant discovery. Plan: [docs/MQTT_APK_RU.md](docs/MQTT_APK_RU.md).

```
./gradlew :mqtt:testDebugUnitTest
./gradlew :mqtt:assembleDebug
./gradlew :mqtt:assembleRelease
```

### App Store APK (`:store`)

Separate app **Dashing Store** (`vad.dashing.store`): catalog and sideload installer for ecosystem + third-party APKs. Primary: Yandex Disk AppStore (`https://disk.yandex.ru/d/KDaHLxbFtPAjYA`, `/release/apps/…` / `/dev/apps/…`). Mirror: Mail.ru Cloud (`https://cloud.mail.ru/public/o49B/3BR5ZvGXA`, same layout; Store falls back Yandex→Mail.ru). Plan: [docs/APP_STORE_PLAN_RU.md](docs/APP_STORE_PLAN_RU.md). Versions: `store/build.gradle.kts` + [store/Changelog.dm](store/Changelog.dm) (bump `versionCode` on every Disk publish). APK file name is `store-<version>-<ru|en>-<debug|release>.apk`; the catalog id stays `tbox-store`. Catalog sections (chips) and client-side paging (10 per page); card files from `apps/<id>/files/` save to `Download/<folder>/` on download. Catalog CLI: `tools/build_apps_catalog.py`. Windows GUI writes both Yandex Disk and Mail.ru sync folders (Yandex is the source; Mail.ru is brought to the same tree, obsolete files removed): `tools/appstore_manager/` (`Запуск.cmd`, [ИНСТРУКЦИЯ.md](tools/appstore_manager/ИНСТРУКЦИЯ.md)).

```
./gradlew :store:testRuDebugUnitTest
./gradlew :store:assembleRuDebug
./gradlew :store:assembleEnDebug
./gradlew :store:assembleRuRelease
./gradlew :store:assembleEnRelease
python tools/test_appstore_catalog.py
```

Product flavors `ru` / `en` (UI language). Catalog APKs use only
`flavor: "ru"` / `"en"` (missing preferred → other language; legacy `default`→`ru`).
Card list / icon / downloads always from **release**; development channel only
swaps version/APK/changelog (fallback to release). The Store itself is catalog
entry `tbox-store` and self-updates from that card. Catalog `installMode: phone`
shows a QR + «Save to Downloads». Per-app changelogs: manager tabs
«Changelog release» / «Changelog dev». Seed merges `tbox-store` / `phone` into
release `catalog.meta.json` (`tools/appstore_manager/ИНСТРУКЦИЯ.md`).

### Data Resize APK (`:dataresize`) and `:adbcore`

Separate app **Расширение /data** (`vad.dashing.dataresize`) for A10 HUs: moves `userdata` to the unpartitioned eMMC tail and grows it, with live progress. Root via localhost ADB + `su`. Design and bench results: [docs/HEAD_UNITS_DEVICE_NOTES_RU.md](docs/HEAD_UNITS_DEVICE_NOTES_RU.md) §6.6–6.8.

`:adbcore` is an Android library with the ADB client (`AdbProtocol`, `AdbConnection`, `AdbAuthKeys`, `AdbTransport`, `AdbEndpoints`, `AdbShellResults`; package `vad.dashing.tbox.adb`), shared by `:app`, `:dataresize`, `:usbaudio`, `:fwunlock`, `:winpatch`, and `:store` (per-app `speed` compile button).

```
./gradlew :adbcore:testDebugUnitTest
./gradlew :dataresize:testDebugUnitTest
./gradlew :dataresize:assembleDebug
./gradlew :dataresize:assembleRelease
```

### USB Audio APK (`:usbaudio`)

Separate app **USB-аудио ГУ** (`vad.dashing.usbaudio`) for A10 HUs: the permanent one-shot USB audio enablement (config with inline usb module written to `/system/etc/audio_policy_configuration.xml` with the eMMC write-protect dance from `:dataresize`, vendor file name removed). TBox Monitor keeps only the temporary bind-overlay variant with boot auto-apply. Design and history: [docs/USB_AUDIO_A10_RU.md](docs/USB_AUDIO_A10_RU.md).

```
./gradlew :usbaudio:testDebugUnitTest
./gradlew :usbaudio:assembleDebug
./gradlew :usbaudio:assembleRelease
```

### Firewall Unlock APK (`:fwunlock`)

Separate app **Файрвол ГУ** (`vad.dashing.fwunlock`) for A10 HUs: permanent Adayo firewall unlock — rewrites `/system/etc/adayo/firewall/AdayoFirewallAppDef.json` (Gson whitelist `{"packageName": ...}` consumed by stock `CarNetworkService`; no wildcard support) with all third-party packages, via localhost ADB + su and the eMMC write-protect dance from `:dataresize`; restarts `com.android.car` to apply without reboot. TBox Monitor keeps the runtime iptables fix (`hufirewall/`) as the safety net for apps installed later. Design: [docs/HEAD_UNITS_DEVICE_NOTES_RU.md](docs/HEAD_UNITS_DEVICE_NOTES_RU.md) §5.2.

```
./gradlew :fwunlock:testDebugUnitTest
./gradlew :fwunlock:assembleDebug
./gradlew :fwunlock:assembleRelease
```

### Window Patch APK (`:winpatch`)

Separate app **AA/CarPlay окна ГУ** (`vad.dashing.winpatch`) for A10 HUs: permanent install/rollback of the universal patched `AndroidAuto` p6 and `CarPlayView` p6 APKs into `/system/app/...` across all known A10 firmwares (`V00.03.07`, `V00.03.16`, `V00.05.09`, `V00.07.12`), with the eMMC write-protect dance from `:dataresize`, via localhost ADB + su (`RootShell` over `:adbcore`). One patch, two launch modes saved in `settings global tbox_winpatch_layout` (`window` = launcher ActivityView 1327×865, `bars` = main display between the status and bottom bars, 1920×864): the winpatch screen buttons write the setting and it survives reboot. The same button rewrites `CarPlayManagerConfig.json` (eMMC write-protect dance) — bars sets the main display to 1920×864 / 345×156 mm and CarPlayView fills that rect 1:1; window restores stock 1920×1080 and letterboxes 16:9 in the launcher window. The iPhone reads the CarPlay size only when it connects. Patched APKs (`AndroidAuto_p6.apk`, `CarPlayView_p6.apk`) and reference stock APKs (`assets/stock/*`) are bundled in assets with pinned MD5s; installer matches the firmware by `ro.build.version.incremental` / `/system` MD5, backs up and restores stock even if `/data/local/tmp` was wiped or a legacy patch (`p1..p5`, or p6 from before the mode switch) is installed, clears dalvik-cache/oat, and reports `TBOX_WINPATCH_*` markers. Design: [docs/LAUNCHER_WINDOW_AA_CARPLAY_RU.md](docs/LAUNCHER_WINDOW_AA_CARPLAY_RU.md) §7.8.

```
./gradlew :winpatch:testDebugUnitTest
./gradlew :winpatch:assembleDebug
./gradlew :winpatch:assembleRelease
```

### Mengbo Camera Preview Test APK (`:camview`)

Separate diagnostic/test app **Тест камер ГУ (Mengbo)** (`vad.dashing.camview`, `arm64-v8a`) for A9 HUs: live preview and pixel format decoding (`ARGB_8888`, `RGB_565`, `UYVY`, `YUYV`, `NV12`) from the Mengbo native SDKs (`MBAvm`, `MBOms`, `MBDms`) and direct shared-memory files (`/early_services/earlydata/*_sharecamera`), with AVM view switching (`nativeSendViewCtrol`) and a draggable/resizable in-app or system overlay window (`TYPE_APPLICATION_OVERLAY`). The clean sensor frames (AIS sockets, qcarcam XML, root-only connect) are [docs/CAMERAS_A9_RU.md](docs/CAMERAS_A9_RU.md); `:camview` reads the processed share buffer, not `ais_server`.

```
./gradlew :camview:assembleDebug
./gradlew :camview:assembleRelease
```

### Shared root service (`:rootsvc`) and `:rootclient`

Separate app **TBox Root** (`vad.dashing.rootsvc`) for A9 HUs: Accessibility + `BOOT_COMPLETED` watchdog arms `mb_daemon` once per boot to start a root `app_process` daemon on abstract socket `vad.dashing.rootsvc` (JSON line protocol v1, package-name allowlist, `script.run`, `helper.ensure`, `wm.*`). Client library: pure Java under `shared/rootsvc/` (DCL copies as-is) and Gradle module `:rootclient`. `:camd` / `:camdbench` call rootsvc first and fall back to `MbDaemonChannel`. Docs and DCL guide: [docs/ROOT_SERVICE_A9_RU.md](docs/ROOT_SERVICE_A9_RU.md). `tools/dcl_install` installs the watchdog from assets and prefers it for boot fixups / short root scripts; legacy `tools/usb_mount` removed. Monitor Settings → System shows the Root-служба card. A10, Dashing Store catalog card — follow-up PRs.

```
./gradlew :rootclient:assembleDebug
./gradlew :rootsvc:testDebugUnitTest
./gradlew :rootsvc:assembleDebug
./gradlew :rootsvc:assembleRelease
```

### Camera window app (`:camd`)

Separate app **Камеры ГУ** (`vad.dashing.camd`). Plan and done/not-done: [docs/CAMD_RU.md](docs/CAMD_RU.md). A9 camera facts: [docs/CAMERAS_A9_RU.md](docs/CAMERAS_A9_RU.md). The window service draws one overlay per camera from the app process. A root executable `camd_grab` (via rootsvc `helper.ensure`, fallback `mb_daemon`) reads `libais_client.so` and writes UYVY under `/mnt/camd-ram`. Local API `127.0.0.1:8770` (`8766` is TBox MQTT): `OPEN`, `CLOSE <id>`, `CLOSE`, `SNAP` / `SNAP FREE` (JPEG stills in tmpfs, 60 s TTL). Inputs 4/5/8/9 stop `AVMapp` until the last of those windows closes, and also while a `SNAP` of those inputs is in flight. A client signed with another key wakes the service with the permission-free `vad.dashing.camd.WAKE` broadcast. `qcarcam_test` remains the 20 s probe only. Car result on 10 Nov 2026: clean frames from inputs 4 and 5 arrive only after `AVMapp` is stopped, and `qcarcam_test` does not put them on screen. The new window is not checked on the car yet. Recording, reverse-gear auto-open, and the TBox/DCL buttons are still later.

```
./gradlew :camd:testDebugUnitTest
./gradlew :camd:assembleDebug
./gradlew :camd:assembleRelease
```

### A10 surround-view test APK (`:camda10`)

Separate test app **Камеры A10** (`vad.dashing.camda10`) for A10 (AutoChips) head units. It requests the four surround cameras through reflective calls on the framework class `com.autochips.atcavm.ATCAVM` in `/system/framework/autochips.jar` (`init`, `setRenderSurface`, `startRender`, `setCurView`); Camera2 is unused. Stock AVM (`com.adayo.app.avm`) is not stopped: the process only asks the running AVM service to draw into the app `SurfaceView`. There are no unit tests; the launcher activity is `exported`. Version 0.1.0 has not been run on an A10 car. Do not publish it to Dashing Store until that run.

```
./gradlew :camda10:assembleDebug
./gradlew :camda10:assembleRelease
```

### HU CPU benchmark (`:camdbench`)

Separate test app **Нагрузка ГУ** (`vad.dashing.camdbench`, `arm64-v8a`; named «Тест нагрузки камер» before 1.3.0) for A/B CPU and memory measurements of the HU: per-core load, all processes, threads of our apps (`vad.dashing.*`) counted by tid in one run and matched by a stable name (no tid, no `Thread-N` number) when two runs are compared, the DCL launcher and `dclwm` with their cpuset / allowed cores / per-core time, memory of our processes and DCL (PSS + swap + GPU, kinds at the end of a run; RSS fallback), GPU busy and clock from `/sys/class/kgsl/kgsl-3d0` when that node can be read, else `/sys/class/kgsl/kgsl` (or a missing-node line when neither has a readable busy file), TBM / Нагрузка ГУ / DCL versions, which launcher ran, HU model, drawing-load phases and minute averages, cpuset share by CPU time and by clock time, foreground switches from `/top-app`, memory growth by two-minute medians, and — when `:camd` takes part — dashcam fps and grabber copy time. A root sampler `camdbench_sampler` (started through rootsvc `script.run`, fallback `mb_daemon`) reads `/proc`, `smaps_rollup`, kgsl memory and busy/clock counters, core frequencies, temperatures; the app writes `report.txt` / `summary.tsv` / raw data to `Download/huload/` (APK `huload-<version>-release.apk`; older runs in `Download/camdbench/` stay in the comparison list) and compares two runs on screen. Actual recording fps is measured from segments finished during the run. Procedure and report format: [docs/HU_LOAD_RU.md](docs/HU_LOAD_RU.md).

```
./gradlew :camdbench:testDebugUnitTest
./gradlew :camdbench:assembleRelease
```

### Git branches

Use **`preRelease`** for pre-release integration; merge to **`master`** when ready to ship. Feature branches branch off `preRelease`, not `master`. See [docs/BRANCHING.md](docs/BRANCHING.md).

### Caveats

- `local.properties` (with `sdk.dir=/opt/android-sdk`) is gitignored but must exist for Gradle to locate the SDK. The update script recreates it on each startup.
- Full end-to-end testing requires a physical Jetour Dashing head unit or hardware-mocking setup: TBox UDP, mbCAN/VHAL bind, and drive-mode CAN signals cannot be emulated here.
- There is no emulator or device available in the cloud VM; builds and unit tests can be verified, but APKs cannot be installed/run here.
- **CAN backend** (`mbCAN` vs `VHAL`) is a runtime head-unit choice, not a build flavor — see `docs/CAN_BACKENDS_RU.md` before changing `UniversalCanRepository` or bind logic.
- **A9 mbCAN JNI is not thread-safe.** Never call `canGet*` / `canSet*` / `getMbCanData` from the main thread; hop to `mbcan-state-apply` (same as `MbCanRepository.execute`). Do not poll mbCAN/VHAL faster than 30 s / 1.5 s burst. Mixer volume is OpenOS/SettingsSvc, not mbCAN — 500 ms max while UI observes. Fast main-thread audio get raced OEM `parseCanData` and SIGABRT’d the process. See [docs/MBCAN_JNI_THREADING_RU.md](docs/MBCAN_JNI_THREADING_RU.md).
- **mbCAN/VHAL parameters**: read/write ids, raw decode, and push/pull behavior for widgets and settings are documented in [docs/MBCAN_VHAL_PARAMETERS_RU.md](docs/MBCAN_VHAL_PARAMETERS_RU.md). Use it when investigating or implementing CAN-backed UI. When adding or changing widgets, toggles, or settings that read or write vehicle properties, **update that doc in the same change** and keep it aligned with `MbCanCommandRegistry`, `FirmwareVehicleJsonMapper`, and domain decoders (`*Domain.kt`, `MbCanSignalStateEngine`).
