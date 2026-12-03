#!/usr/bin/env python3
"""Генератор фиктивных CAN-кадров климата Jetour Dashing для стендовой проверки
esp32-climate-display (Waveshare ESP32-S3-Touch-LCD-7, второй CAN платы через
USB-C и трансивер SN65HVD230, режим listen-only).

Модель кадра повторяет декод приложения (CanFramesProcess.kt):
  0x52F  b5 = левая уставка °C x 4 (0 = невалидно);
         b6 = правая °C x 8, либо 1/2 = echo SYNC (выкл/вкл), правую не трогает;
         b0 = вентилятор (старший ниббл 0..7 или F = авто) и направление (младший, здесь 7);
         b1 = флаги: 0x01 рециркуляция, 0x20 A/C, 0x80 задний обогрев.

--discovery один раз шлёт пример каждого разобранного ID (страница CAR на экране)
и неизвестный 0x5EE, чтобы в логе появился "new CAN id".

Транспорты (только stdlib):
  --mock              печатать кадры в консоль, без железа
  --slcan COM5        slcan-совместимый адаптер (CANable и клоны), COM / /dev/tty*
  --socketcan can0    Linux SocketCAN (CAN_RAW)

Примеры:
  python tools/climate_can_sim.py --mock --frames 5
  python tools/climate_can_sim.py --slcan COM5 --interval 0.5
  python tools/climate_can_sim.py --slcan COM5 --value 22.5
  python tools/climate_can_sim.py --slcan COM5 --discovery --frames 0
"""
import argparse
import struct
import sys
import time

CAN_ID_CLIMATE_SET = 0x52F
CAN_DLC = 8
TEMP_MIN_C10 = 160
TEMP_MAX_C10 = 300
DEFAULT_STEP_C10 = 5

# Примеры с ровными числами для страницы CAR. Байт в байте — как CanFramesProcess.
DEMO_FRAMES = [
    (0x430, bytes([0x05, 0x00, 125, 0x00, 50, 0x01, 0xE2, 0x40])),  # 80 км/ч, 12.5 В, 50%, 123456 км
    (0x502, bytes([0x00, 0x05, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00])),  # 80.0 км/ч точная
    (0x0FA, bytes([0x0C, 0x80, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00])),  # 800 об/мин
    (0x501, bytes([0x00, 0x00, 184, 0x00, 0x00, 0x00, 0x00, 0x00])),  # ОЖ 90 °C
    (0x4E0, bytes([0x00, 0x00, 0x05, 0x00, 0x00, 0x00, 0x00, 0x00])),  # 8.0 л/100
    (0x530, bytes([0x00, 0x00, 0x01, 0xA4, 0x00, 0x00, 0x00, 0x00])),  # 420 км
    (0x535, bytes([0x00, 0x00, 0x00, 0x00, 0x00, 124, 70, 0x00])),  # салон 22.0, улица -5.0
    (0x53A, bytes([0x00, 0x0C, 0x00, 0x28, 0x00, 0x00, 0x00, 0x00])),  # AQI 12/40
    (0x300, bytes([0x3B, 0x00, 120, 0x00, 0x00, 0x00, 0x00, 0x00])),  # D3 ECO, масло 80
    (0x305, bytes([90, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00])),  # круиз 90
    (0x287, bytes([0x00, 0x00, 0x00, 0x00, 0x13, 0x88, 0x00, 0x00])),  # ТО 5000 км
    (0x2E9, bytes([0x00, 0x00, 10, 0x00, 0x00, 0x00, 0x00, 0x00])),
    (0x310, bytes([0x00, 0xA0, 0x00, 0xA0, 0x00, 0xA0, 0x00, 0xA0])),  # 10 км/ч ×4
    (0x51B, bytes([0x00, 0x00, 0x00, 90, 90, 90, 90, 90])),  # шина 30 °C, 2.50 бар
    (0x0C4, bytes([0x80, 0x0F, 0x0F, 0x00, 0x00, 0x00, 0x00, 0x00])),  # руль 1.0°, скорость 15
    (0x394, bytes([0x00, 0x00, 0x80, 0x9F, 0x00, 0x00, 0x00, 0x00])),  # эхо 10.0°
    (0x392, bytes([0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00])),  # левый поворот
    (0x391, bytes([0x48, 0x00, 0xC8, 0x00, 0x00, 0x00, 0x00, 0x00])),  # дверь открыта
    (0x393, bytes([0x11, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00])),  # ручник
    (0x4F0, bytes([0x28, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00])),  # EPB apply
    (0x313, bytes([0x04, 0x9B, 0x04, 0x9B, 0x01, 0x00, 0x00, 0x00])),  # ESP 10 км/ч, тормоз
    (0x316, bytes([0x04, 0x9B, 0x04, 0x9B, 0x00, 0x01, 0x00, 0x00])),
    (0x490, bytes([0x00, 0x01, 0x21, 0x00, 0x40, 0x00, 0x02, 0xF5])),  # подсветка, яркость 2, цвет 3
    (0x5C4, bytes([0x00, 0x00, 0x00, 0x00, 0x2B, 0x00, 0x00, 0x00])),  # сиденья H2 / V1
    (0x5FF, bytes([0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00])),  # стёкла заблокированы
    (0x5EE, bytes(8)),  # неизвестный ID, только для лога
]


def build_climate_set(celsius, fan_nibble, flags, right):
    raw4 = int(round(celsius * 4))
    if raw4 <= 0 or raw4 > 255:
        return None
    data = bytearray(CAN_DLC)
    data[0] = ((fan_nibble & 0x0F) << 4) | 0x07
    data[1] = flags & 0xFF
    data[5] = raw4 & 0xFF
    data[6] = right & 0xFF
    return CAN_ID_CLIMATE_SET, bytes(data), raw4


class MockCan:
    def send(self, can_id, data):
        sys.stdout.write(
            time.strftime("%H:%M:%S")
            + "  0x%03X  [%s]\n" % (can_id, " ".join("%02X" % b for b in data))
        )
        sys.stdout.flush()

    def close(self):
        pass


class SlcanCan:
    def __init__(self, port, baud):
        self._handle = None
        self._fd = None
        if sys.platform == "win32":
            self._handle = self._open_win32(port, baud)
        else:
            self._fd = self._open_posix(port, baud)

    @staticmethod
    def _open_win32(port, baud):
        import ctypes
        from ctypes import wintypes

        class _DCB(ctypes.Structure):
            _fields_ = [
                ("DCBlength", wintypes.DWORD),
                ("BaudRate", wintypes.DWORD),
                ("fFlags", wintypes.DWORD),
                ("wReserved", wintypes.WORD),
                ("XonLim", wintypes.WORD),
                ("XoffLim", wintypes.WORD),
                ("ByteSize", wintypes.BYTE),
                ("Parity", wintypes.BYTE),
                ("StopBits", wintypes.BYTE),
                ("XonChar", ctypes.c_char),
                ("XoffChar", ctypes.c_char),
                ("ErrorChar", ctypes.c_char),
                ("EofChar", ctypes.c_char),
                ("EvtChar", ctypes.c_char),
                ("wReserved2", wintypes.WORD),
            ]

        class _COMMTIMEOUTS(ctypes.Structure):
            _fields_ = [
                ("ReadIntervalTimeout", wintypes.DWORD),
                ("ReadTotalTimeoutMultiplier", wintypes.DWORD),
                ("ReadTotalTimeoutConstant", wintypes.DWORD),
                ("WriteTotalTimeoutMultiplier", wintypes.DWORD),
                ("WriteTotalTimeoutConstant", wintypes.DWORD),
            ]

        k32 = ctypes.windll.kernel32
        name = "\\\\.\\%s" % port
        handle = k32.CreateFileW(name, 0xC0000000, 0, None, 3, 0, None)
        if handle in (-1, 0xFFFFFFFFFFFFFFFF):
            raise OSError("COM-порт %s не открылся" % port)
        dcb = _DCB()
        dcb.DCBlength = ctypes.sizeof(_DCB)
        if not k32.GetCommState(handle, ctypes.byref(dcb)):
            raise OSError("GetCommState failed")
        dcb.BaudRate = baud
        dcb.fFlags = 0x0001
        dcb.ByteSize = 8
        dcb.Parity = 0
        dcb.StopBits = 0
        if not k32.SetCommState(handle, ctypes.byref(dcb)):
            raise OSError("SetCommState failed")
        timeouts = _COMMTIMEOUTS(0xFFFFFFFF, 0, 0, 0, 0)
        if not k32.SetCommTimeouts(handle, ctypes.byref(timeouts)):
            raise OSError("SetCommTimeouts failed")
        return handle

    @staticmethod
    def _open_posix(port, baud):
        import os
        import termios

        fd = os.open(port, os.O_WRONLY | os.O_NOCTTY)
        attrs = termios.tcgetattr(fd)
        attrs[0] = 0
        attrs[1] = 0
        attrs[2] = termios.CS8 | termios.CLOCAL | termios.CREAD
        attrs[3] = 0
        speed = getattr(termios, "B%d" % baud, termios.B115200)
        attrs[4] = speed
        attrs[5] = speed
        termios.tcsetattr(fd, termios.TCSANOW, attrs)
        return fd

    def send(self, can_id, data):
        payload = ("t%03X%d%s\r" % (can_id, len(data), data.hex().upper())).encode("ascii")
        if self._handle is not None:
            import ctypes
            written = ctypes.c_ulong(0)
            ok = ctypes.windll.kernel32.WriteFile(
                self._handle, payload, len(payload), ctypes.byref(written), None
            )
            if not ok or written.value != len(payload):
                raise OSError("WriteFile failed")
        else:
            import os
            os.write(self._fd, payload)

    def close(self):
        if self._handle is not None:
            import ctypes
            ctypes.windll.kernel32.CloseHandle(self._handle)
            self._handle = None
        if self._fd is not None:
            import os
            os.close(self._fd)
            self._fd = None


class SocketcanCan:
    def __init__(self, iface):
        import socket
        self._sock = socket.socket(socket.AF_CAN, socket.SOCK_RAW, socket.CAN_RAW)
        self._sock.bind((iface,))

    def send(self, can_id, data):
        self._sock.send(
            struct.pack("=IB3x8s", can_id, len(data), bytes(data).ljust(CAN_DLC, b"\x00"))
        )

    def close(self):
        self._sock.close()


def parse_args():
    p = argparse.ArgumentParser(
        description="Фиктивный CAN-климат для стенда esp32-climate-display (0x52F, °C x 4)",
        formatter_class=argparse.RawDescriptionHelpFormatter,
    )
    g = p.add_mutually_exclusive_group()
    g.add_argument("--mock", action="store_true", help="консоль, без железа")
    g.add_argument("--slcan", metavar="PORT", help="slcan-адаптер: COM5 / /dev/ttyACM0")
    g.add_argument("--socketcan", metavar="IFACE", help="Linux SocketCAN: can0")
    p.add_argument("--baud", type=int, default=115200, help="скорость COM slcan (115200)")
    p.add_argument("--interval", type=float, default=1.0, help="период кадров 0x52F, с")
    p.add_argument("--start", type=float, default=16.0, help="низ качания, °C")
    p.add_argument("--stop", type=float, default=30.0, help="верх качания, °C")
    p.add_argument("--step", type=float, default=0.5, help="шаг качания, °C")
    p.add_argument("--value", type=float, help="фиксированное значение °C, без качания")
    p.add_argument("--frames", type=int, default=0, help="число кадров 0x52F (0 = бесконечно)")
    p.add_argument("--discovery", action="store_true", help="разово послать прочие известные ID")
    return p.parse_args()


def main():
    args = parse_args()
    if args.slcan:
        can = SlcanCan(args.slcan, args.baud)
    elif args.socketcan:
        can = SocketcanCan(args.socketcan)
    elif args.mock:
        can = MockCan()
    else:
        print("Транспорт не задан: --mock / --slcan PORT / --socketcan IFACE", file=sys.stderr)
        return 2

    step = max(DEFAULT_STEP_C10, int(round(args.step * 10)))
    lo = TEMP_MIN_C10 + max(0, (int(round(args.start * 10)) - TEMP_MIN_C10) // step) * step
    hi = TEMP_MIN_C10 + max(0, (int(round(args.stop * 10)) - TEMP_MIN_C10) // step) * step
    if args.value is not None:
        temp_c10 = TEMP_MIN_C10 + max(0, (int(round(args.value * 10)) - TEMP_MIN_C10) // step) * step
    else:
        temp_c10 = lo
    direction = 1

    try:
        if args.discovery:
            for did, payload in DEMO_FRAMES:
                can.send(did, payload)
                sys.stdout.write("discovery 0x%03X\n" % did)
                time.sleep(0.05)

        sent = 0
        while args.frames <= 0 or sent < args.frames:
            celsius = temp_c10 / 10.0
            raw4 = int(round(celsius * 4))
            fan = 0x0F if sent % 16 == 15 else (sent // 2) % 8
            flags = 0x20
            if (sent // 4) % 2 == 0:
                flags |= 0x01
            if (sent // 8) % 2 == 0:
                flags |= 0x80
            if sent % 10 == 9:
                right = 0x02 if (sent // 10) % 2 == 0 else 0x01
            else:
                right = (raw4 * 2) & 0xFF
            frame = build_climate_set(celsius, fan, flags, right)
            if frame is None:
                print("setpoint %.1f C вне диапазона, кадр не послан" % celsius, file=sys.stderr)
                return 2
            can_id, data, raw4 = frame
            can.send(can_id, data)
            print(
                "0x%03X b0=%02X b1=%02X b5=%3d b6=%02X left=%.1f"
                % (can_id, data[0], data[1], data[5], data[6], raw4 / 4.0)
            )
            sent += 1
            if args.value is None:
                nxt = temp_c10 + direction * step
                if nxt > hi:
                    direction = -1
                    nxt = temp_c10 + direction * step
                elif nxt < lo:
                    direction = 1
                    nxt = temp_c10 + direction * step
                temp_c10 = nxt
            time.sleep(args.interval)
    except KeyboardInterrupt:
        pass
    finally:
        can.close()
    return 0


if __name__ == "__main__":
    sys.exit(main())
