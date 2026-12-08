# ESP32-S3 companion firmware

Target: **ESP32-S3-DevKitC-1** (N16R8 or N8R8).  
Firmware version: `ESP_COMPANION_FW_VERSION` in `main/protocol.h`; история — [Changelog.dm](Changelog.dm). (**0.14.3+** `phoneSnap.glass` → page 1 `body[10]`; **0.14.2+** chunked/retried `bleStatus` after hello for HU reboot CDC; **0.10.0+** phone companion BLE, shared list of 20; **0.9.0+** SoftAP router; **0.8.0+** Shelly Blu / BTHome).  
Stack: ESP-IDF 5.x + TinyUSB CDC (USB Device).

## Build

```bash
# Install ESP-IDF, then:
cd firmware/esp32-companion
idf.py set-target esp32s3
idf.py build
idf.py -p PORT flash monitor
```

CI (GitHub Actions **Build Companion Firmware**) builds the same target and uploads
`esp32_companion.bin` (OTA) plus bootloader/partition helpers as an artifact — see root README.

Use the **USB-UART** port for flashing; connect the head unit to the **ESP32-S3 USB** (native) port for CDC.

**PC flash guide (RU):** [docs/ESP32_COMPANION_FLASH_PC_RU.md](../../docs/ESP32_COMPANION_FLASH_PC_RU.md) — first UART install (`idf.py` / `esptool`), CDC OTA via `tools_cdc_ota_flash.py`, artifacts from Actions.

Готовый комплект: [прошивка/ИНСТРУКЦИЯ.md](прошивка/ИНСТРУКЦИЯ.md). `Прошить.cmd` пишет bootloader, таблицу разделов, `ota_data` и приложение через общий [`firmware/esptool.exe`](../esptool.exe) 5.6.0 в порт USB-UART.

## Protocol

Newline-delimited JSON v1 — see [docs/ESP32_COMPANION_RU.md](../../docs/ESP32_COMPANION_RU.md).

Firmware **0.5.0+**: optional MCP2515 CAN. JSON `canTx` / `canBaud` / `canFilter`; `canLightBegin`/`canLightEnd` stream compact 14-byte records inside the same OTA framing as UM980 bridge (`0xA5 0x5A | u16be len | payload | u32be crc32`). Record: flags (EXT/RTR/TX) + id BE + DLC + 8 data bytes.

## Default pins

Full wiring diagrams (RU): [docs/ESP32_COMPANION_WIRING_RU.md](../../docs/ESP32_COMPANION_WIRING_RU.md).

| Function | GPIO |
|----------|------|
| UM980 UART RX | 18 |
| UM980 UART TX | 17 |
| Inputs 0–3 | 1–4 |
| Relays / SSR 0–1 | 9–10 |
| MCP2515 MOSI | 11 |
| MCP2515 SCK | 12 |
| MCP2515 MISO | 13 |
| MCP2515 CS | 14 |
| Mag I2C SDA | 5 |
| Mag I2C SCL | 6 |

UM980 VCC = 3.3 V, UART 115200 8N1. Default caps: 4 inputs, 2 outputs.

### MCP2515 CAN (optional)

HW-184 module via SPI. If the module is 5 V, use a bidirectional level shifter (e.g. EM-409) on SCK/SI/SO/CS. Leave INT disconnected (firmware polls). Crystal default **8 MHz**, bitrate default **500 kbit/s**.

Firmware **0.5.0+**: optional MCP2515 CAN. JSON `canTx` / `canBaud` / `canFilter`; `canLightBegin`/`canLightEnd` stream compact 14-byte records inside the same OTA framing as UM980 bridge (`0xA5 0x5A | u16be len | payload | u32be crc32`). Record: flags (EXT/RTR/TX) + id BE + DLC + 8 data bytes.

Firmware **0.7.0+**: GNSS and magnetometer are **auto-detected** at boot (no user chip selection). GNSS: UM980 (VERSIONA), u-blox (UBX-MON-VER / NEO-M8N), or generic NMEA with UART baud sweep. Magnetometer I2C drivers: RM3100, MMC5983, IST8310, HMC5883L, HMC5983, QMC5883L. `hello` adds `gnss` / `gnssChip` / `gnssModel`; `magChip` is the active autodetected chip.

Firmware **0.6.0+**: optional magnetometer on I2C (SDA GPIO 5, SCL GPIO 6, 400 kHz). Stream `t:mag` ~10 Hz.
