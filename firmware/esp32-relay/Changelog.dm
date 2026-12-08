# Changelog — ESP32 Relay (`firmware/esp32-relay`)

Версия прошивки: `RELAY_FW_VERSION` в `main/relay_version.h` (semver).
При выпуске поднять строку версии и дописать блок с тем же номером сверху.
Готовый комплект: `прошивка/` (после `idf.py build` обновить `.bin`).

0.1.0
1. Плата ESP32_Relay X1_V1.2: реле GPIO16, кнопка сброса сопряжения G19, LED статуса G23, UART-прошивка.
2. NimBLE GATT-клиент к сервису телефона компаньона: PAIR `0x11`, команды `0x30` / статус `0x31`, NVS, импульс и latch.
