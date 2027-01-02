# Миграция DCL `dclwm` → `vad.dashing.rootsvc` (protocol v16)

**Аудитория:** разработчик Dashing Club Launcher (`ras.dashing.tbox.launcher`).  
**Сторона службы:** `:rootsvc` ≥ **1.1.0** (soft reboot recovery — с **1.1.3**).

## Что меняется

| Было (DCL alone) | Стало (с rootsvc 1.1.0) |
| :--- | :--- |
| Свой `dclwm.dex` + `mb_daemon` / autorun | Helper + Session живут в `rootsvc.dex`, старт из демона службы |
| Abstract socket `dclwm` от DCL helper | Тот же socket `dclwm` слушает **rootsvc** (один владелец на загрузку) |
| `registerVdAgent` → `ras.dashing.tbox.launcher.api` | Push совместимости **сохраняется**; параллельно Binder регистрируется в `vad.dashing.rootsvc.api` |
| Одноклиентный VdAgent | Multi-client `(uid, slot)`; `RELEASE_ALL` только слоты вызывающего UID |

## Рекомендуемый порядок на стороне DCL

1. **Detect:** `RootSvcClient.isUp()` / `hello` → в ответе `server >= 1.1.0`, `dclwmProtocolVersion=16`, `vdMultiClient=true`, в `caps` есть `wm.*` и `vd.*`.
2. **Окна:** перевести Home/resize/minimize/dismiss/freeform на JSON `wm.*` (как в [DCL_ROOT_SERVICE_FOR_VENDOR_RU.md](DCL_ROOT_SERVICE_FOR_VENDOR_RU.md)). Legacy `LIST`/`RESIZE`/… на `dclwm` остаётся на переходный период.
3. **VD Binder:**
   - Сначала `vd.ensure_agent` (или legacy `REGISTER_VD_AGENT`).
   - Затем `acquireUnstableContentProviderClient("vad.dashing.rootsvc.api").call("getVdAgent", …)` → `vd_binder` + `version=16`.
   - Пока DCL provider push жив — можно принимать Binder и со старого `registerVdAgent`; не держать оба daemon’а, слушающих `dclwm`.
4. **Не** копировать `dclwm.dex` в files DCL и **не** армить autorun для helper, если rootsvc уже ответил `VERSION`/`hello` с v16.
5. Feature-flag fallback на старый Starter оставить до OTA/rollback-проверки на ГУ; после стабилизации — отдельным релизом убрать DEX asset / autorun / DCL-only push.

## Caps (пакет `ras.dashing.tbox.launcher`)

Выдаются: `wm.*` (включая `wm.force_stop` с 1.1.2), `vd.use`, `vd.launch`, `vd.input`, `vd.ensure_agent`, `vd.launch_split`, `vd.move_package`, `vd.send_key`, `vd.focus`, `usb.unlock`, `helper.ensure`, `script.run`, …  
Не выдаются обычным профилем: `vd.admin`. `FORCE_STOP` в Session по-прежнему отклоняет DCL/rootsvc/launcher/system пакеты.

## Ошибки

Как у rootsvc: `forbidden`, `bad_args`, `failed`, `busy`, `not_found`, `unsupported`. Legacy socket: `ERR forbidden` / `ERR launcher` / `ERR bad_args` / `ERR unknown` / `OK 16` для `VERSION`. На JSON-канале Session `ERR launcher` мапится в `"err":"forbidden","msg":"launcher"` (не `failed`).

## Приёмка на ГУ (после обновления службы)

- Холодный boot без `/sdcard` → позже `vd.ensure_agent` и attach VD работают.
- Перезапуск root helper **не** обязан убивать совместимый VdAgent, пока жив тот же `system_server`.
- После soft reboot (`system_server` перезапустился, ядро нет) старый VdAgent держит мёртвые Binder: клиент заново делает `vd.ensure_agent` → `getVdAgent` → attach. Служба 1.1.3 сама перезапускает агента и демон; клиентский таймаут `vd.ensure_agent` — не меньше 15 с.
- Смерть процесса DCL чистит только его `(uid, slot)`; чужие VD живы.
