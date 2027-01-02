# Штатные приложения головного устройства

На головном устройстве уже стоят штатные программы прошивки. Их не нужно путать с TBox Monitor, Dashing Store и DCL.

Полные каталоги пакетов: [STOCK_APPS_ANDROID9_MBCAN_RU.md](STOCK_APPS_ANDROID9_MBCAN_RU.md) и [STOCK_APPS_ANDROID10_VHAL_RU.md](STOCK_APPS_ANDROID10_VHAL_RU.md). Ниже — зачем нужны основные приложения и что можно скрыть.

Скрывать пакет: вкладка **ADB** TBox Monitor, режим **TCP**, команда `pm hide имя.пакета`, затем перезагрузка. Подробнее: [ADB_TBOX_MONITOR_RU.md](ADB_TBOX_MONITOR_RU.md).

## Android 9

| Приложение | Пакет | Зачем нужно |
|---|---|---|
| Штатный лаунчер | `com.wt.launcher3` | Рабочий стол с карточками |
| Список приложений | `com.android.launcherWT` | Список установленных программ |
| System UI | `com.android.systemui` | Шторка, уведомления, плавающая кнопка «Домой» |
| Настройки автомобиля | `com.mengbo.carsettings` | Штатные настройки машины |
| Климат | `com.mengbo.acsettings` | Кондиционер и климат |
| Системные настройки | `com.mengbo.systemsettings` | Настройки самого ГУ |
| Круговой обзор | `com.mengbo.avm` | Камеры 360° |
| Телефон | `com.autopai.car.dialer` | Звонки по Bluetooth |
| Локальный плеер | `com.wt.multimedia.local` | Музыка с USB |
| Видео | `com.wt.multimedia.video` | Видеоплеер |
| Файлы | `com.wtcl.filemanager` | Файловый менеджер |
| Голосовой помощник | `com.iflytek.cutefly.speechclient.hmi` | Штатный голос iFlytek |
| Клиент голоса | `com.mengbo.speechclient` | Связь голосового помощника с ГУ |
| Электронное руководство | `com.mengbo.electronicmanual` | Руководство на экране |
| EasyConnect | `net.easyconn` | Проекция телефона CarbitLink |
| Обновления | `com.mengbo.carota`, `com.wutong.fota` | Обновление автомобиля и ГУ. Старую прошивку поверх новой: [HU_FIRMWARE_ROLLBACK_RU.md](HU_FIRMWARE_ROLLBACK_RU.md) |

Не скрывайте настройки автомобиля, климат, круговой обзор, телефон, Bluetooth, System UI без отдельной подготовки и системные службы.

На стенде Android 9 без сбоев скрывали пакеты, которые обычному водителю не нужны. Скорость появления экрана от этого почти не менялась:

| Пакет | Зачем он в прошивке |
|---|---|
| `com.autopai.iottube` | IoT-туннель. На машине не нужен, при загрузке заметно грузит процессор |
| `com.iflytek.cutefly.speechclient.hmi` | Голосовой помощник. Скрывают, если голос не нужен |
| `com.mengbo.speechclient` | Клиент голосового помощника |
| `com.mengbo.electronicmanual` | Электронное руководство |
| `com.android.cellbroadcastreceiver` | Экстренные оповещения оператора |
| `com.android.managedprovisioning` | Настройка рабочего профиля |
| `com.android.onetimeinitializer` | Разовая инициализация |
| `com.android.traceur` | Системная трассировка |
| `com.android.printspooler` | Печать |
| `com.qualcomm.qti.qms.service.connectionsecurity` | Телеметрия Qualcomm |
| `com.qualcomm.qti.qms.service.telemetry` | Телеметрия Qualcomm |
| `com.wt.smartlog` | Сбор логов |
| `com.wt.multimedia.local` | Штатный USB-плеер. Скрывать только если им не пользуются |

Штатный лаунчер `com.wt.launcher3` скрывают только когда уже есть другой рабочий стол. Порядок: `pm enable com.wt.launcher3`, сразу `pm hide com.wt.launcher3`, затем перезагрузка. Одного `pm disable-user` мало: процесс всё равно стартует.

System UI на Android 9 можно скрыть, но тогда нужны свои обои. Иначе загрузка ждёт около 30 секунд. Это делает установщик DCL. Вручную тот же шаг описан в инструкции установщика.

Обработчик USB `android.car.usb.handler` установщик DCL скрывает всегда: с флешкой он открывал чёрный экран поверх рабочего стола.

## Android 10

| Приложение | Пакет | Зачем нужно |
|---|---|---|
| Лаунчер | `com.adayo.launcher` | Рабочий стол и окна приложений |
| System UI | `com.android.systemui` | Шторка и системные панели |
| Настройки автомобиля | `com.adayo.app.carsettings` | Штатные настройки машины |
| Климат | `com.adayo.app.hvac` | Кондиционер |
| Системные настройки | `com.hk.systemsettings` | Яркость, свет, звук |
| Круговой обзор | `com.adayo.app.avm` | Камеры 360° |
| Голосовой помощник | `com.iflytek.cutefly.speechclient.hmi` | Штатный голос, на Android 10 уже установлен |
| Радио | `com.adayo.service.radio` | Радио ГУ |
| Bluetooth | `com.adayo.bt` | Телефон и контакты |
| Android Auto | `com.adayo.androidauto` | Android Auto |
| CarPlay | `com.adayo.carplay` | Apple CarPlay |
| Связь с TBox | `com.adayo.service.tboxservice` | Служба блока TBox |
| Электронное руководство | `com.haoke.instruction` | Руководство на экране |

Список скрытия Android 9 на Android 10 не переносили. На Android 10 нельзя считать безопасным скрытие лаунчера, System UI, климата, настроек автомобиля, кругового обзора, Bluetooth, Android Auto, CarPlay и службы TBox. DCL на Android 10 пока не ставится, поэтому штатный лаунчер там оставляют.
