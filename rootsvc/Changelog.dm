# Changelog — Root-служба ГУ (`:rootsvc`, `vad.dashing.rootsvc`)

Версии APK: `versionName` / `versionCode` в `rootsvc/build.gradle.kts`.
При публикации поднять **versionCode** на 1 и править **versionName** (semver); сюда — блок с тем же номером сверху.
Имя APK: `rootsvc-<versionName>-<debug|release>.apk`.

1.1.3
1. После soft reboot (`system_server` без перезагрузки ядра) VdAgent завершается при мёртвом Binder системы (код 10), `vd.ensure_agent` проверяет здоровье через `PUSH_BINDER` и перезапускает только свой PID; демон перезапускается целиком (код 43). `iam_null` не убивает агента сразу; `DeadObjectException` от смерти провайдера не завершает агента; таймаут чтения `PUSH_BINDER` перезапускает только со второго раза подряд.
2. Недоступный `pm` больше не считается удалённым пакетом сторожа; клиент до готовности framework получает `busy` / `framework_not_ready`. Повторная публикация Binder при старте APK `vad.dashing.rootsvc`. `script.run` у DCL сохранён; таймаут `vd.ensure_agent` не меньше 15 с.
3. На Android 9 таймаут чтения `LocalSocket` (`IOException: Try again` / `EAGAIN`) считается таймаутом, а не отказом сокета: первый такой `PUSH_BINDER` не убивает VdAgent. Пока агент занят медленным push, следующий `ensure` не убивает его как stale; счётчик таймаутов сбрасывается при spawn; бюджет `ensure` 12 с.

1.1.2
1. `wm.force_stop` в `Allowlist.DCL_CAPS` для `ras.dashing.tbox.launcher` (JSON-канал без legacy `dclwm` fallback).
2. `FORCE_STOP` в Session отклоняет DCL/rootsvc/launcher/system пакеты (`ForceStopPolicy`).
3. Session `ERR launcher` → JSON `"err":"forbidden","msg":"launcher"` (`SessionTextErrors` / `SessionJsonBridge`), в т.ч. для `wm.force_stop` своего пакета DCL.

1.1.1
1. `ServiceLog` пишет только в stderr; прямой open/rotate файла `/data/local/vad-rootsvc/rootsvc.log` убран (файл по-прежнему наполняется redirect’ом `supervisor.sh` / EnsureDaemon).

1.1.0
1. Интеграция DCL `dclwm` protocol v16 в демон: Session/Helper/VdAgent в `rootsvc.dex`, legacy abstract socket `dclwm`, JSON `wm.*` на общем Session, команды `vd.*`, multi-client VD `(uid, slot)`, ContentProvider `vad.dashing.rootsvc.api` (`registerVdAgent` / `getVdAgent`).
2. PID/log VdAgent и helper — в `/data/local/vad-rootsvc/` (не private files DCL); CLASSPATH агента — `rootsvc.dex`.
3. В `hello`: `dclwmProtocolVersion` / `vdBinderVersion` / `vdMultiClient`; caps `vd.use`/`vd.launch`/`vd.input`/… для DCL, у остальных клиентов — `vd.use`+`vd.ensure_agent` без admin.

1.0.6
1. Своя иконка (шестерня с `#`, adaptive icon с монохромным слоем) вместо системного замка; `ic_launcher-playstore.png` 512 px для карточки магазина.

1.0.5
1. `wm.list` на A9 видит задачи (раньше `tasks` был пустым): стеки через Binder `getAllStackInfos()`, запасной путь — разбор настоящего `am stack list`; `visible` из платформы, в ответе прямоугольник стека (`stackLeft`…`stackBottom`).
2. `wm.resize` / `wm.minimize` / `wm.dismiss` через Binder `resizeStack` / `resizeTask` / `removeStack`, `am` — запасной путь с кодом выхода; результат перечитывается, при несовпадении `failed`. Нет `taskId` → `bad_args`.
3. Режимы кнопки «домой» DCL: `wm.move_to_back`, `wm.set_windowing_mode`, `wm.restore_freeform` (в `hello.caps` лаунчера).
4. Клиент читает ответ блокирующе с `SO_RCVTIMEO` вместо опроса каждые 20 мс; служба ждёт строку запроса не дольше 1 с.
5. `helper.ensure` находит старый помощник по `/proc/<pid>/cmdline` (dex-помощники видны в `ps` как `app_process`); `Shell` дожидается всего вывода команды.

1.0.4
1. Re-arm убивает группу процессов супервизора (`kill -9 -"$pid"`), а не только оболочку — иначе `app_process` держал сокет, новый супервизор получал EADDRINUSE и уходил в crashloop.

1.0.3
1. После ACK сбой клиента — `UNKNOWN_OUTCOME` (не `UNAVAILABLE`), чтобы не было двойного выполнения через mb_daemon; `script.run` обрезает stdout/stderr до 4 КиБ.
2. `pm list packages -U` кэшируется (60 с); для `ping` пакеты не ищутся.
3. ACK на потоке accept; ограниченная очередь → `busy`; `script.run` сериализован.
4. Каталог службы 0711, `state`/`.ver` 0644 — crashloop и версия помощника читаются сторожем, Monitor и camd.
5. `MY_PACKAGE_REPLACED` / `versionMatches` / `admin.upgrade` обновляют живой dex; boot-скрипт убивает старый супервизор при re-arm.
6. `RootSvcClient.waitBootWindow` / `callWithBootWait` (5 с в первые 60 с); сторож только на A9 Mengbo.

1.0.2
1. Команды `status` и `admin.restart` для карточки Monitor; `SERVER_VERSION` 1.0.2.
2. `admin.restart` выходит с кодом 43 — супервизор сбрасывает счётчик падений и перезапускает без паузы (код 0 больше не считается крашем).
3. ENSURE с `force` обходит skip при crashloop (кнопка «Перезапустить» в Monitor, когда служба уже мертва).

1.0.1
1. На ГУ A9 (API 28) ENSURE снова может писать `/sdcard/vad_rootsvc_boot.sh`: в манифесте `READ/WRITE_EXTERNAL_STORAGE`, экран запрашивает право.
2. `supervisor.sh` в APK всегда с LF (`.gitattributes`, нормализация при сборке и при копировании из assets) — CRLF ломал `sh` на ГУ.
3. Клиент подключается к сокету без timed `connect` на API ≤28 (`UnsupportedOperationException` на A9).

1.0.0
1. Первая поставка общей root-службы для ГУ Android 9 (Mengbo): APK-сторож со спецвозможностью и `BOOT_COMPLETED`, супервизор и `app_process`-демон на абстрактном сокете `vad.dashing.rootsvc`, JSON-протокол v1, клиентская библиотека `shared/rootsvc` / модуль `:rootclient`, протокол захвата канала `mb_daemon`. A10 и миграция потребителей — отдельными PR.
