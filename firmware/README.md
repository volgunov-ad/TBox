# Прошивки ESP32

| Проект | Назначение |
|--------|------------|
| [esp32-companion](esp32-companion/) | Компаньон HU (CDC / BLE / SoftAP / GNSS / реле) |
| [esp32-climate-display](esp32-climate-display/) | Климат-дисплей Waveshare 7" |
| [esp32-relay](esp32-relay/) | BLE-реле ESP32_Relay X1_V1.2 |

Общий **`esptool.exe` 5.6.0** (Windows amd64) лежит здесь, в корне `firmware/`.
Скрипты `*/прошивка/flash.ps1` сначала ищут `esptool.exe` рядом с собой, иначе берут этот файл.
Каждый проект ведёт свой [Changelog.dm](esp32-companion/Changelog.dm).
