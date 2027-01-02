# Общая root-служба A9 (`vad.dashing.rootsvc`)

A9-only в v1. План и решения Андрея (26.11.2026): Project store `docs/shared-root-service-plan.md`. Код: модуль `:rootsvc` (APK-сторож + dex демона), клиент `shared/rootsvc/` и `:rootclient`. Хвост `tools/dclwm` (`ArmScript` / `Starter`) исправлен под протокол захвата канала в том же PR.

## Архитектура

```
 Клиенты (Monitor, camd, DCL, dcl_install, …)
        │  абстрактный сокет "vad.dashing.rootsvc" (SO_PEERCRED → пакеты)
        ▼
 rootsvc (app_process, uid 0)  ← supervisor.sh (root, цикл перезапуска)
        ▲                                   ▲
        │ PING / HELLO                      │ один взвод за загрузку
 APK-сторож vad.dashing.rootsvc ────────────┘ A9: mb_daemon (/sdcard/autorun.sh)
   • AccessibilityService (ранний старт)
   • BOOT_COMPLETED / MY_PACKAGE_REPLACED / ENSURE
```

- Подпись: репозиторный `keystore/debug.keystore` (как у остальных программ).
- Режим дилера (`/sdcard/dcl_dealer.flag`): служба **продолжает работать**.
- A10 в v1 нет.

## Сборка

```
./gradlew :rootsvc:assembleDebug
./gradlew :rootsvc:assembleRelease
./gradlew :rootsvc:testDebugUnitTest
./gradlew :rootclient:assembleDebug
```

APK: `rootsvc/build/outputs/apk/…/rootsvc-<version>-<debug|release>.apk`. Dex демона собирается задачей `buildDaemonDex` и кладётся в `rootsvc/src/main/assets/rootsvc.dex` (gitignore: не коммитить, если попадёт в дерево — артефакт сборки; в git только исходники и `supervisor.sh`).

## Клиентский API

Пакет `vad.dashing.rootsvc.client` (чистая Java + `LocalSocket`).

| Класс | Назначение |
|---|---|
| `RootSvcClient` | `call(cmd, args, timeoutMs)`, `isUp()`, `kick(Context)` |
| `RootSvcResult` | `Kind`: OK / FAILED / REJECTED / UNKNOWN_OUTCOME / UNAVAILABLE |
| `FallbackContract` | когда идти старым путём (`shouldFallback`) |
| `MbDaemonChannel` | протокол захвата канала §3.4 (`vad.dashing.mbdaemon.lock`) |
| `Allowlist` | пакеты и возможности (только имя пакета, без подписи) |
| `WireCodec` | JSON-строки v1 |

Gradle-модули: `implementation(project(":rootclient"))` или `java.srcDir("../shared/rootsvc/java")` (эта папка не входит в `:monitor-shared`).

```java
RootSvcResult r = RootSvcClient.call("svc.ctl",
    new JSONObject().put("action", "stop").put("name", "AVMapp"), 5_000);
if (FallbackContract.shouldFallback(r, "svc.ctl")) {
    RootSvcClient.kick(context);
    // legacy mb_daemon arm with MbDaemonChannel …
}
```

С главного потока не вызывать. `RootSvcClient.waitBootWindow()` / `callWithBootWait(...)` ждут сокет до 5 с в первые 60 с после boot (`BOOT_WAIT_MS` / `BOOT_WINDOW_MS`). camd, camdbench и dcl_install используют это; DCL может звать те же методы из скопированного клиента.

### Ошибки и fallback (кратко)

| Исход | Действие клиента |
|---|---|
| нет сокета / нет ACK за 1 с → `UNAVAILABLE` | старый путь + `kick` |
| `unsupported` / `proto` → `REJECTED` | старый путь |
| `forbidden` / `bad_args` / `unknown_cmd` | **не** старый путь |
| `failed` | **не** повторять старым путём |
| ACK есть, сбой IO / таймаут результата / слишком длинная строка → `UNKNOWN_OUTCOME` | старый путь только для идемпотентных (**не** для `script.run`) |
| `busy` (очередь рабочих потоков полна) → `REJECTED` | `shouldFallback(busy)` = false — свой retry |

## Команды v1

`ping`, `hello`, `admin.upgrade`, `pkg.*`, `settings.*` (в т.ч. `a11y.add/remove`), `svc.ctl` (`AVMapp`), `usb.unlock`, `wallpaper.set`, `helper.ensure`, `wm.list/resize/minimize/dismiss/move_to_back/set_windowing_mode/restore_freeform/force_stop`, `vd.ensure_agent/launch/launch_split/move_package/send_key/focus` (+ caps `vd.use`/`vd.input`/`vd.admin`), `power.reboot`, `script.run`.

С 1.1.0 демон поднимает legacy abstract socket `dclwm` (protocol v16) и system `VdAgent` (uid 1000); Binder выдаётся через ContentProvider `content://vad.dashing.rootsvc.api` (`getVdAgent` / внутренний `registerVdAgent`). Миграция DCL: [DCL_DCLWM_ROOTSVC_MIGRATION_RU.md](DCL_DCLWM_ROOTSVC_MIGRATION_RU.md).

## Soft reboot (`system_server` без перезагрузки ядра), с 1.1.3

Падение `surfaceflinger` перезапускает zygote / `system_server` / приложения; ядро живо. `ServiceMain` и `VdAgent` (uid 1000) стартуют вне zygote и переживают этот soft reboot, но внутри остаются мёртвые Binder-прокси. `ping` / `PING` на `@dclwm_vd` при этом ещё отвечают.

Порядок восстановления:

1. `VdAgent` при `DeadObjectException` / `DeadSystemException` завершается с кодом **10**, только если мёртв Binder `system_server`. Смерть приложения-провайдера даёт `ERR provider_dead` и агента не убивает. `iam_null` сам по себе процесс не завершает.
2. `vd.ensure_agent` больше не считает агента живым только по `PING`. Здоровье — ответ `PUSH_BINDER`. `DeadObject` / `DeadSystem` / отказ сокета → убить свой PID (точный аргумент cmdline `vad.dashing.dclwm.VdAgent`), дождаться сокета, поднять новый агент, один повтор. `iam_null`: ждать framework до 3 с; убивать только если `pm path android` уже отвечает. Таймаут чтения `PUSH_BINDER` — `ERR push_timeout`; на Android 9 это `IOException` «Try again» / `EAGAIN`, а не `SocketTimeoutException`. Рестарт со второго раза подряд, в том числе если следующий `PING` тоже не дождался ответа, пока агент ещё занят. Бюджет команды 12 с; клиентский таймаут не меньше 15 с.
3. Поток `rootsvc-fw-watch` раз в 3 с сверяет PID + starttime `system_server`. При смене: причина `system_server_pid_changed old=… new=…` в `rootsvc.log` и `dclwm_vd.log`, остановка старого VdAgent, новые команды → `busy`, ожидание текущих (до 3 с; `script.run` — до 120 с), выход демона с кодом **43**. Супервизор стартует сразу, без счётчика падений. `supervisor.sh` не менялся.
4. Новый демон ждёт готовность framework (`pm path android` → `package:`; `sys.boot_completed` после soft reboot может остаться `1`). Маркер `/data/local/vad-rootsvc/dclwm_vd.wanted` хранит `boot_id`: VdAgent поднимается сам только если в этой загрузке ядра он уже был нужен. Повторы `PUSH_BINDER`: 2, 3, 5, 5, затем 10 с, максимум 120 с. На обычном boot агент по-прежнему стартует по запросу.
5. Пока `pm` не отвечает, недоступный `pm` не считается удалённым пакетом сторожа (иначе был `exit(0)` и crashloop). Клиент получает `busy` / `framework_not_ready`, не `forbidden`.
6. Перезапуск только APK `vad.dashing.rootsvc`: через 1,5 с провайдер зовёт `vd.ensure_agent` с `{"republish":true}`. Без маркера `wanted` ответ `ok` / `detail:"idle"`.

`dclwm_vd.log` пишет время `MM-dd HH:mm:ss.SSS`. `script.run` у DCL сохранён.

### Стенд A9, 31.12.2026

Стенд `192.168.1.128`, модель `X50`, Android 9. На ГУ стоял rootsvc **1.1.2**, его обновили до **1.1.3**. Soft reboot сделан через `mb_daemon`: `stop`, затем `start` (`adb shell` без root отвечает `stop: must be root`). Ядро не перезагружалось.

После reboot новые PID: `system_server` 1222 → 28562, `VdAgent` 21315 → 29270. `vd.ensure_agent` → `ok`, `getVdAgent` → `status=ok`. Окно VD снова открылось, касание внутри окна сработало. Серии `DeadObjectException` в `dclwm_vd.log` не было.

Не запускались: `kill -9` процесса `system_server`, три soft reboot подряд, перезагрузка ядра.

camd **0.9.17**: после reboot служба ответила, граббер стартовал. Кадров камер нет: на стенде нет сенсоров, `qcarcam_initialize` вернул **4**.

Авторизация: **только имя пакета** (uid → `pm list packages -U`, кэш 60 с; для `ping` lookup не делается). uid 0 — всегда. `script.run` — у всех пакетов из allowlist, включая DCL (`ras.dashing.tbox.launcher`); на службе сериализован (один одновременно). `stdout`/`stderr` в ответе обрезаются до 4 КиБ с хвоста.

Каталог `/data/local/vad-rootsvc` — `0711`, `state`, `helpers/*.ver`, `helpers/*.log` и `rootsvc.log` — `0644` (сторож читает crashloop, camd — версию/лог граббера без `su`).

Журнал демона (`ServiceLog`): только **stderr** (строки `I …` / `W …`). Отдельной записи в файл и ротации в Java нет. `supervisor.sh` (и boot-скрипт `EnsureDaemon`) уже перенаправляют stdout/stderr `app_process` в `/data/local/vad-rootsvc/rootsvc.log` (`>> … 2>&1`) и делают `chmod 644` на этот файл; туда же супервизор пишет свои `restart code=…`. Константа `RootSvcProtocol.LOG_PATH` — путь этого redirect, не API записи из Java.

Сторож (`EnsureDaemon`) армит только на A9 Mengbo (`RELEASE=9` + `ro.wt.solution.provider=MB`). При замене APK сравнивает `hello.server` с `SERVER_VERSION` и вызывает `admin.upgrade`.

## Протокол захвата `mb_daemon`

`MbDaemonChannel`: bind `vad.dashing.mbdaemon.lock` → ждать чужой `autorun.sh` → тело в свой файл → `autorun.sh` = `exec sh <тело>` через rename → флаг + `setprop` → ждать nonce в маркере. **Nonce в маркер пишет само тело скрипта** (`echo … > mark`); канал только ждёт. Скрипт **не** удаляет `$0` / общий флаг / не сбрасывает свойство.

Авторизация пакетов на службе: `pm list packages -U` (не Binder `getPackagesForUid`). Ограничения DCL «appops/a11y/helper только для себя» в v1 **не проверяются**. `wm.*` (с 1.0.5) идут Binder-вызовами `IActivityManager`, `am` — запасной путь с проверкой кода выхода; после действия служба перечитывает стеки и отвечает `failed`, если результат не применился.

## Потребители

| Клиент | Статус |
|---|---|
| `:camd` / `:camdbench` | переведены: rootsvc primary + `MbDaemonChannel` fallback (`CamdRootChannel` / `RootChannel`) |
| `:camd` (0.9.15+) | запасной `usb.unlock` при загрузке, если SystemUI скрыт и флешка не смонтирована через 10 с; через службу; без пакета службы (0.9.16+) — через `mb_daemon` |
| `dcl_install` | ставит APK из assets, выдаёт storage + a11y; бут-фикс и короткие скрипты через службу |
| Dashing Store | follow-up: карточка каталога |
| Monitor | карточка Root-служба в Настройки → Система |
| UsbMount | удалён (`tools/usb_mount/`); `dcl_install` делает `pm uninstall vad.dashing.usbmount` |

Явный broadcast: `vad.dashing.rootsvc.ENSURE` (exported). Пакет в `<queries>` у клиентов.

Сторожу нужно `WRITE_EXTERNAL_STORAGE` (A9 / API 28), иначе не записать `/sdcard/vad_rootsvc_boot.sh`. Установщик (`dcl_install` / Store follow-up) или `pm grant vad.dashing.rootsvc android.permission.WRITE_EXTERNAL_STORAGE`; экран приложения тоже запрашивает право.

---

## Раздел для разработчика DCL

Полная инструкция вендору: **[DCL_ROOT_SERVICE_FOR_VENDOR_RU.md](DCL_ROOT_SERVICE_FOR_VENDOR_RU.md)** (протокол, `wm.*`, fallback, allowlist). Окна legacy: [DCL_WINDOW_HELPER_RU.md](DCL_WINDOW_HELPER_RU.md).

Кратко: если службы нет — DCL работает как сейчас. Пакет `ras.dashing.tbox.launcher` — по имени (без подписи). Клиент: скопировать `shared/rootsvc/java/vad/dashing/rootsvc/client/*.java`. При живой службе — `usb.unlock` + `wm.*`, `/sdcard/autorun.sh` и отдельный `dclwm` в этой загрузке не трогать. Legacy — с `MbDaemonChannel` (без безусловного `rm -f "$0"` / `setprop ''`).
