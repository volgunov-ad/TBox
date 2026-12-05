#!/usr/bin/env python3
"""Генератор фиктивных CAN-кадров климата Jetour Dashing для стендовой проверки
esp32-climate-display (Waveshare ESP32-S3-Touch-LCD-7, CAN платы через
трансивер SN65HVD230).

Статус блока климата уходит кадром 0x470 (CGW_CEM_IPM), как в MCU ГУ (DWARF):
  b0[2:7] правая °C×2, b0[1:0]+b1[7:4] левая °C×2, b1[3:0] вентилятор 0..7;
  b2[6:7] рециркуляция 1 внутри / 2 снаружи, b2[2:4] обдув VHAL 0..4;
  b3[6] задний обогрев; b5[5] A/C display, b5[4] SYNC, b5[3] авто.

Команды панели — IHU_5 (0x52F), те же битовые поля, что IlPutTxIHU_5_* MCU.
После первой команды качание останавливается и 0x470 повторяет уставку.

--discovery один раз шлёт пример каждого разобранного ID (страница CAR на экране)
и неизвестный 0x5EE, чтобы в логе появился "new CAN id".

Транспорты (только stdlib):
  --mock              печатать кадры в консоль, без железа
  --gsusb             CANable / candleLight в режиме gs_usb (WinUSB, не COM)
  --slcan COM5        slcan-совместимый адаптер, COM / /dev/tty*
  --socketcan can0    Linux SocketCAN (CAN_RAW)

Примеры:
  python tools/climate_can_sim.py --mock --frames 5
  python tools/climate_can_sim.py --gsusb --interval 0.5 --discovery

Команды панели (0x52F) печатаются строкой «команда» (gs_usb).
  python tools/climate_can_sim.py --slcan COM5 --interval 0.5
  python tools/climate_can_sim.py --slcan COM5 --value 22.5
"""
import argparse
import struct
import sys
import threading
import time

CAN_ID_CLIMATE_SET = 0x52F
CAN_ID_CLIMATE_STATUS = 0x470
CAN_DLC = 8
CAN_ERR_FLAG = 0x20000000
CAN_ERR_ACK = 0x00000020
CAN_ERR_BUSOFF = 0x00000040
CAN_EFF_FLAG = 0x80000000
_PRINT = threading.Lock()
TEMP_MIN_C10 = 160
TEMP_MAX_C10 = 300
DEFAULT_STEP_C10 = 5
BUS = None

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


def emit(line):
    with _PRINT:
        print(line, flush=True)


def format_bus_frame(can_id, data):
    hexb = " ".join("%02X" % b for b in data)
    shown = can_id & 0x1FFFFFFF
    ident = "0x%08X" % shown if can_id & CAN_EFF_FLAG else "0x%03X" % shown
    if shown == CAN_ID_CLIMATE_SET and len(data) >= 7 and not (can_id & CAN_EFF_FLAG):
        fan = (data[0] >> 4) & 0x0F
        auto = ((data[4] >> 3) & 0x03) == 2 or fan == 0x0F
        if auto:
            fan_s = "авто"
        elif fan <= 7:
            fan_s = "%d" % fan
        else:
            fan_s = "?"
        left_raw = (data[5] >> 1) & 0x7F
        right_raw = ((data[6] >> 2) & 0x3F) | ((data[5] & 0x01) << 6)
        sync = data[6] & 0x03
        left = " лев %.1f" % (left_raw / 2.0) if 32 <= left_raw <= 60 else ""
        right = " прав %.1f" % (right_raw / 2.0) if 32 <= right_raw <= 60 else ""
        sync_s = ""
        if sync == 2:
            sync_s = " sync вкл"
        elif sync == 1:
            sync_s = " sync выкл"
        return (
            "команда %s вентилятор %s обдув %d рецирк %s A/C %s зад %s%s%s%s  [%s]"
            % (
                ident,
                fan_s,
                data[0] & 0x07,
                "вкл" if (data[1] & 0x03) == 0x01 else "выкл",
                "вкл" if ((data[1] >> 4) & 0x03) == 0x02 else "выкл",
                "вкл" if ((data[1] >> 6) & 0x03) == 0x02 else "выкл",
                left,
                right,
                sync_s,
                hexb,
            )
        )
    return "RX %s [%s]" % (ident, hexb)


def build_climate_set(celsius, fan_nibble, flags, right):
    """Legacy helper: packs IHU_5 temps as °C×2 in MCU bitfields."""
    raw2 = int(round(celsius * 2))
    if raw2 < 32 or raw2 > 60:
        return None
    right_raw = right
    if isinstance(right, float):
        right_raw = int(round(right * 2))
    data = bytearray(CAN_DLC)
    data[0] = ((fan_nibble & 0x0F) << 4)
    data[1] = flags & 0xFF
    data[5] = ((raw2 & 0x7F) << 1) | ((right_raw >> 6) & 0x01)
    data[6] = ((right_raw & 0x3F) << 2)
    return CAN_ID_CLIMATE_SET, bytes(data), raw2


class MockCan:
    def send(self, can_id, data):
        sys.stdout.write(
            time.strftime("%H:%M:%S")
            + "  0x%03X  [%s]\n" % (can_id, " ".join("%02X" % b for b in data))
        )
        sys.stdout.flush()
        return True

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
        return True

    def close(self):
        if self._handle is not None:
            import ctypes
            ctypes.windll.kernel32.CloseHandle(self._handle)
            self._handle = None
        if self._fd is not None:
            import os
            os.close(self._fd)
            self._fd = None


class GsUsbCan:
    """CANable gs_usb (candleLight) через WinUSB. На шине 500 кбит/с."""

    GUID = (0xC15B4308, 0x04D3, 0x11E6, (0xB3, 0xEA, 0x60, 0x57, 0x18, 0x9E, 0x64, 0x43))

    def __init__(self, bitrate=500000):
        if sys.platform != "win32":
            raise OSError("gs_usb в этом скрипте открывается только на Windows")
        import ctypes
        from ctypes import wintypes

        self._ctypes = ctypes
        self._wintypes = wintypes
        self._kernel = ctypes.WinDLL("kernel32", use_last_error=True)
        self._setup = ctypes.WinDLL("setupapi", use_last_error=True)
        self._winusb = ctypes.WinDLL("winusb", use_last_error=True)
        self._file = None
        self._iface = ctypes.c_void_p()
        self._pipe_out = None
        self._pipe_in = None
        self._packet_size = 32
        # One-shot: do not hardware-retry 0x52F against the panel's own 0x52F.
        self._mode_flags = 1 << 3
        self._yield_until = 0.0
        self._rxbuf = bytearray()
        self._running = False
        self._timing = None
        self._stop = threading.Event()
        self._reader = None
        self._cv = threading.Condition()
        self._pending = set()
        self._echo_seq = 1
        self._bus_off = False
        self._rx_count = 0
        try:
            self._open(bitrate)
        except Exception:
            self.close()
            raise

    def _check(self, ok, what):
        if not ok:
            err = self._ctypes.get_last_error()
            raise OSError("%s, ошибка Windows %s" % (what, err))

    def _device_path(self):
        ctypes = self._ctypes
        wintypes = self._wintypes

        class GUID(ctypes.Structure):
            _fields_ = [
                ("Data1", wintypes.DWORD),
                ("Data2", wintypes.WORD),
                ("Data3", wintypes.WORD),
                ("Data4", ctypes.c_ubyte * 8),
            ]

        data1, data2, data3, data4 = self.GUID
        guid = GUID(data1, data2, data3, (ctypes.c_ubyte * 8)(*data4))

        class IFACE(ctypes.Structure):
            _fields_ = [
                ("cbSize", wintypes.DWORD),
                ("InterfaceClassGuid", GUID),
                ("Flags", wintypes.DWORD),
                ("Reserved", ctypes.c_void_p),
            ]

        self._setup.SetupDiGetClassDevsW.restype = ctypes.c_void_p
        self._setup.SetupDiGetClassDevsW.argtypes = [
            ctypes.POINTER(GUID), wintypes.LPCWSTR, ctypes.c_void_p, wintypes.DWORD
        ]
        self._setup.SetupDiEnumDeviceInterfaces.argtypes = [
            ctypes.c_void_p, ctypes.c_void_p, ctypes.POINTER(GUID), wintypes.DWORD, ctypes.POINTER(IFACE)
        ]
        self._setup.SetupDiGetDeviceInterfaceDetailW.argtypes = [
            ctypes.c_void_p, ctypes.POINTER(IFACE), ctypes.c_void_p,
            wintypes.DWORD, ctypes.POINTER(wintypes.DWORD), ctypes.c_void_p,
        ]
        self._setup.SetupDiDestroyDeviceInfoList.argtypes = [ctypes.c_void_p]
        devs = self._setup.SetupDiGetClassDevsW(
            ctypes.byref(guid), None, None, 0x12
        )
        invalid = ctypes.c_void_p(-1).value
        if not devs or devs == invalid:
            raise OSError("не удалось опросить WinUSB")
        try:
            info = IFACE()
            info.cbSize = ctypes.sizeof(IFACE)
            self._check(
                self._setup.SetupDiEnumDeviceInterfaces(
                    devs, None, ctypes.byref(guid), 0, ctypes.byref(info)
                ),
                "CANable gs_usb не найден",
            )
            needed = wintypes.DWORD(0)
            self._setup.SetupDiGetDeviceInterfaceDetailW(
                devs, ctypes.byref(info), None, 0, ctypes.byref(needed), None
            )
            buf = ctypes.create_string_buffer(needed.value)
            cb = 8 if ctypes.sizeof(ctypes.c_void_p) == 8 else 6
            ctypes.cast(buf, ctypes.POINTER(wintypes.DWORD))[0] = cb
            self._check(
                self._setup.SetupDiGetDeviceInterfaceDetailW(
                    devs, ctypes.byref(info), buf, needed, None, None
                ),
                "путь WinUSB не прочитался",
            )
            # cbSize occupies the first DWORD; the path itself starts at the next WCHAR.
            return ctypes.wstring_at(ctypes.addressof(buf) + ctypes.sizeof(wintypes.DWORD))
        finally:
            self._setup.SetupDiDestroyDeviceInfoList(devs)

    def _overlapped(self):
        ctypes = self._ctypes
        wintypes = self._wintypes

        class OVERLAPPED(ctypes.Structure):
            _fields_ = [
                ("Internal", ctypes.c_void_p),
                ("InternalHigh", ctypes.c_void_p),
                ("Offset", wintypes.DWORD),
                ("OffsetHigh", wintypes.DWORD),
                ("hEvent", ctypes.c_void_p),
            ]

        self._kernel.CreateEventW.restype = ctypes.c_void_p
        self._kernel.CreateEventW.argtypes = [
            ctypes.c_void_p, wintypes.BOOL, wintypes.BOOL, wintypes.LPCWSTR
        ]
        event = self._kernel.CreateEventW(None, True, False, None)
        self._check(event, "событие USB")
        overlapped = OVERLAPPED()
        overlapped.hEvent = event
        return overlapped

    def _finish_io(self, ok, overlapped, what):
        ctypes = self._ctypes
        wintypes = self._wintypes
        err = ctypes.get_last_error()
        if not ok and err not in (0, 997):
            self._kernel.CloseHandle(overlapped.hEvent)
            self._raise_usb(what, err)
        if not ok:
            self._kernel.WaitForSingleObject.argtypes = [ctypes.c_void_p, wintypes.DWORD]
            self._kernel.WaitForSingleObject.restype = wintypes.DWORD
            waited = self._kernel.WaitForSingleObject(overlapped.hEvent, 800)
            if waited != 0:
                self._kernel.CloseHandle(overlapped.hEvent)
                raise OSError("%s: CANable не ответил за 0.8 с" % what)
        transferred = wintypes.DWORD(0)
        self._winusb.WinUsb_GetOverlappedResult.argtypes = [
            ctypes.c_void_p, ctypes.c_void_p, ctypes.POINTER(wintypes.DWORD), wintypes.BOOL
        ]
        done = self._winusb.WinUsb_GetOverlappedResult(
            self._iface, ctypes.byref(overlapped), ctypes.byref(transferred), False
        )
        err = ctypes.get_last_error()
        self._kernel.CloseHandle(overlapped.hEvent)
        if not done:
            self._raise_usb(what, err)
        return transferred.value

    def _raise_usb(self, what, err):
        if err == 31:
            raise OSError(
                "%s: CANable открылся, но сбросил запрос (Windows 31). "
                "Выньте адаптер из USB и вставьте снова." % what
            )
        raise OSError("%s, ошибка Windows %s" % (what, err))

    def _control(self, request_type, request, value, index, payload):
        ctypes = self._ctypes
        wintypes = self._wintypes
        # The 8-byte setup packet is passed in one register. A ctypes Structure
        # would be passed as a pointer and the device would stall the request.
        packet = struct.unpack(
            "<Q",
            struct.pack("<BBHHH", request_type, request, value, index, len(payload)),
        )[0]
        self._winusb.WinUsb_ControlTransfer.argtypes = [
            ctypes.c_void_p, ctypes.c_uint64, ctypes.c_void_p, wintypes.ULONG,
            ctypes.POINTER(wintypes.ULONG), ctypes.c_void_p,
        ]
        buf = ctypes.create_string_buffer(payload)
        overlapped = self._overlapped()
        transferred = wintypes.ULONG(0)
        ok = self._winusb.WinUsb_ControlTransfer(
            self._iface, packet, buf, len(payload), ctypes.byref(transferred), ctypes.byref(overlapped)
        )
        got = self._finish_io(ok, overlapped, "контрольный запрос gs_usb %s" % request)
        return buf.raw[:got]

    def _open(self, bitrate):
        ctypes = self._ctypes
        wintypes = self._wintypes
        path = self._device_path()
        self._kernel.CreateFileW.restype = ctypes.c_void_p
        self._kernel.CreateFileW.argtypes = [
            wintypes.LPCWSTR, wintypes.DWORD, wintypes.DWORD, ctypes.c_void_p,
            wintypes.DWORD, wintypes.DWORD, ctypes.c_void_p,
        ]
        self._kernel.CloseHandle.argtypes = [ctypes.c_void_p]
        self._winusb.WinUsb_Initialize.argtypes = [ctypes.c_void_p, ctypes.POINTER(ctypes.c_void_p)]
        self._winusb.WinUsb_Free.argtypes = [ctypes.c_void_p]
        self._file = self._kernel.CreateFileW(
            path, 0xC0000000, 3, None, 3, 0x40000080, None
        )
        self._check(self._file not in (None, 0, ctypes.c_void_p(-1).value), "WinUSB не открылся")
        self._check(
            self._winusb.WinUsb_Initialize(self._file, ctypes.byref(self._iface)),
            "WinUsb_Initialize",
        )

        class IFDESC(ctypes.Structure):
            _fields_ = [
                ("bLength", ctypes.c_ubyte),
                ("bDescriptorType", ctypes.c_ubyte),
                ("bInterfaceNumber", ctypes.c_ubyte),
                ("bAlternateSetting", ctypes.c_ubyte),
                ("bNumEndpoints", ctypes.c_ubyte),
                ("bInterfaceClass", ctypes.c_ubyte),
                ("bInterfaceSubClass", ctypes.c_ubyte),
                ("bInterfaceProtocol", ctypes.c_ubyte),
                ("iInterface", ctypes.c_ubyte),
            ]

        class PIPE(ctypes.Structure):
            _fields_ = [
                ("PipeType", ctypes.c_int),
                ("PipeId", ctypes.c_ubyte),
                ("MaximumPacketSize", wintypes.USHORT),
                ("Interval", ctypes.c_ubyte),
            ]

        self._winusb.WinUsb_QueryInterfaceSettings.argtypes = [
            ctypes.c_void_p, ctypes.c_ubyte, ctypes.c_void_p
        ]
        self._winusb.WinUsb_QueryPipe.argtypes = [
            ctypes.c_void_p, ctypes.c_ubyte, ctypes.c_ubyte, ctypes.c_void_p
        ]
        desc = IFDESC()
        self._check(
            self._winusb.WinUsb_QueryInterfaceSettings(self._iface, 0, ctypes.byref(desc)),
            "описание интерфейса",
        )
        for index in range(desc.bNumEndpoints):
            pipe = PIPE()
            self._check(
                self._winusb.WinUsb_QueryPipe(self._iface, 0, index, ctypes.byref(pipe)),
                "канал USB",
            )
            if pipe.PipeType == 2 and (pipe.PipeId & 0x80) == 0:
                self._pipe_out = pipe.PipeId
                self._packet_size = pipe.MaximumPacketSize or self._packet_size
            elif pipe.PipeType == 2 and (pipe.PipeId & 0x80) != 0:
                self._pipe_in = pipe.PipeId
        if self._pipe_out is None or self._pipe_in is None:
            raise OSError("у gs_usb нет пары каналов")

        self._winusb.WinUsb_AbortPipe.argtypes = [ctypes.c_void_p, ctypes.c_ubyte]
        self._winusb.WinUsb_ResetPipe.argtypes = [ctypes.c_void_p, ctypes.c_ubyte]
        self._winusb.WinUsb_ReadPipe.argtypes = [
            ctypes.c_void_p, ctypes.c_ubyte, ctypes.c_void_p,
            wintypes.ULONG, ctypes.POINTER(wintypes.ULONG), ctypes.c_void_p,
        ]
        self._control(0x41, 0, 1, 0, struct.pack("<I", 0x0000BEEF))
        raw = self._control(0xC1, 4, 0, 0, b"\x00" * 40)
        _feature, clock = struct.unpack_from("<II", raw)
        timing = self._timing_for(clock, bitrate)
        if timing is None:
            raise OSError("тактовая gs_usb %s Гц, скорость %s не задана" % (clock, bitrate))
        self._timing = timing
        # A previous run can leave the controller bus-off with a full echo queue.
        # START alone does not clear that; RESET does.
        self._mode(0, required=False)
        self._control(0x41, 1, 0, 0, timing)
        self._mode(1, required=True)
        self._bus_off_recover()
        self._running = True
        self._reader = threading.Thread(target=self._reader_loop, name="gsusb-rx", daemon=True)
        self._reader.start()
        print("gs_usb %d кбит/с, эхо кадров читается" % (bitrate // 1000), file=sys.stderr)
        self._winusb.WinUsb_ResetPipe(self._iface, self._pipe_in)
        self._winusb.WinUsb_ResetPipe(self._iface, self._pipe_out)

    def _bus_off_recover(self):
        # candleLight request 32. Older firmware rejects it; bus-off still
        # clears on RESET+START when the request is unsupported.
        try:
            self._control(0x41, 32, 0, 0, struct.pack("<I", 0))
        except OSError:
            pass

    def _can_state(self):
        try:
            raw = self._control(0xC1, 14, 0, 0, b"\x00" * 12)
        except OSError:
            return None
        if len(raw) < 12:
            return None
        return struct.unpack("<III", raw[:12])

    def _mode(self, mode, required):
        try:
            flags = self._mode_flags if mode == 1 else 0
            self._control(0x41, 2, 0, 0, struct.pack("<II", mode, flags))
        except OSError:
            if required:
                raise

    def _restart_channel(self):
        if not self._timing:
            return
        print("gs_usb: перезапуск контроллера", file=sys.stderr)
        if self._pipe_in is not None:
            self._winusb.WinUsb_AbortPipe(self._iface, self._pipe_in)
        self._mode(0, required=False)
        self._control(0x41, 1, 0, 0, self._timing)
        self._mode(1, required=True)
        self._bus_off_recover()
        time.sleep(0.05)
        with self._cv:
            self._pending.clear()
            self._bus_off = False
            self._cv.notify_all()

    def _note_frame(self, raw):
        if len(raw) < 20:
            return
        echo_id, can_id = struct.unpack_from("<II", raw)
        bus = None
        with self._cv:
            self._rx_count += 1
            if echo_id != 0xFFFFFFFF:
                self._pending.discard(echo_id)
                self._bus_off = False
            elif (can_id & CAN_ERR_FLAG) and (can_id & (CAN_ERR_ACK | CAN_ERR_BUSOFF)):
                # ACK/bus-off live in the low bits of an error id. A normal
                # 0x52F has the same bit set and must still be delivered.
                self._bus_off = True
                self._pending.clear()
            elif (can_id & CAN_ERR_FLAG) == 0:
                dlc = raw[8] & 0x0F
                bus = (can_id, bytes(raw[12:12 + min(dlc, 8)]))
                self._yield_until = time.monotonic() + 0.3
            self._cv.notify_all()
        if bus is not None:
            if BUS is not None:
                BUS.note_command(bus[0], bus[1])
            emit(format_bus_frame(bus[0], bus[1]))

    @staticmethod
    def _frame_ok(buf):
        if len(buf) < 20 or buf[8] > 8 or buf[9] != 0:
            return False
        echo_id, can_id = struct.unpack_from("<II", buf)
        if echo_id != 0xFFFFFFFF and echo_id > 15:
            return False
        if can_id & CAN_ERR_FLAG:
            return echo_id == 0xFFFFFFFF
        if can_id & CAN_EFF_FLAG:
            return False
        return can_id <= 0x7FF

    def _ingest(self, chunk):
        self._rxbuf.extend(chunk)
        while len(self._rxbuf) >= 20:
            if not self._frame_ok(self._rxbuf):
                del self._rxbuf[0]
                continue
            self._note_frame(bytes(self._rxbuf[:20]))
            del self._rxbuf[:20]
        if len(self._rxbuf) > 256:
            del self._rxbuf[:-20]

    def _reader_loop(self):
        ctypes = self._ctypes
        wintypes = self._wintypes
        self._kernel.WaitForSingleObject.argtypes = [ctypes.c_void_p, wintypes.DWORD]
        self._kernel.WaitForSingleObject.restype = wintypes.DWORD
        self._winusb.WinUsb_GetOverlappedResult.argtypes = [
            ctypes.c_void_p, ctypes.c_void_p, ctypes.POINTER(wintypes.DWORD), wintypes.BOOL
        ]
        buf = ctypes.create_string_buffer(max(64, self._packet_size))
        while not self._stop.is_set():
            overlapped = self._overlapped()
            transferred = wintypes.ULONG(0)
            ok = self._winusb.WinUsb_ReadPipe(
                self._iface, self._pipe_in, buf, len(buf), ctypes.byref(transferred),
                ctypes.byref(overlapped),
            )
            err = ctypes.get_last_error()
            # A synchronous completion does not signal the overlapped event.
            if ok:
                got_n = transferred.value
                self._kernel.CloseHandle(overlapped.hEvent)
            elif err == 997:
                while not self._stop.is_set():
                    if self._kernel.WaitForSingleObject(overlapped.hEvent, 200) == 0:
                        break
                if self._stop.is_set():
                    self._winusb.WinUsb_AbortPipe(self._iface, self._pipe_in)
                    self._kernel.CloseHandle(overlapped.hEvent)
                    break
                got = wintypes.DWORD(0)
                done = self._winusb.WinUsb_GetOverlappedResult(
                    self._iface, ctypes.byref(overlapped), ctypes.byref(got), False
                )
                err = ctypes.get_last_error()
                self._kernel.CloseHandle(overlapped.hEvent)
                if not done:
                    # 170/995: the pipe is still busy after an abort. Reset before
                    # posting another read, or every later echo is lost.
                    if err in (31, 170, 995):
                        self._winusb.WinUsb_ResetPipe(self._iface, self._pipe_in)
                    time.sleep(0.02)
                    continue
                got_n = got.value
            else:
                self._kernel.CloseHandle(overlapped.hEvent)
                if self._stop.is_set():
                    break
                if err in (31, 170, 995):
                    self._winusb.WinUsb_ResetPipe(self._iface, self._pipe_in)
                time.sleep(0.05)
                continue
            if got_n:
                self._ingest(buf.raw[:got_n])

    @staticmethod
    def _timing_for(clock, bitrate):
        # prop=1, phase1=12, phase2=2, sjw=1 → 16 квантов, точка 87.5 %.
        if bitrate <= 0 or clock % bitrate:
            return None
        brp = clock // (bitrate * 16)
        if brp < 1 or brp > 1024:
            return None
        return struct.pack("<5I", 1, 12, 2, 1, brp)

    def _write_out(self, payload):
        buf = self._ctypes.create_string_buffer(payload)
        overlapped = self._overlapped()
        transferred = self._wintypes.ULONG(0)
        self._winusb.WinUsb_WritePipe.argtypes = [
            self._ctypes.c_void_p, self._ctypes.c_ubyte, self._ctypes.c_void_p,
            self._wintypes.ULONG, self._ctypes.POINTER(self._wintypes.ULONG), self._ctypes.c_void_p,
        ]
        ok = self._winusb.WinUsb_WritePipe(
            self._iface, self._pipe_out, buf, len(payload), self._ctypes.byref(transferred),
            self._ctypes.byref(overlapped),
        )
        self._finish_io(ok, overlapped, "отправка кадра")

    def send(self, can_id, data):
        pause = self._yield_until - time.monotonic()
        if pause > 0:
            time.sleep(pause)
        with self._cv:
            echo = self._echo_seq % 16
            self._echo_seq += 1
        payload = struct.pack(
            "<IIBBBB8s", echo, can_id & 0x7FF, len(data), 0, 0, 0, bytes(data).ljust(8, b"\x00")
        )
        # A missing echo is one lost frame, not a reason to stop the stream.
        self._write_out(payload)
        return True

    def close(self):
        self._stop.set()
        with self._cv:
            self._cv.notify_all()
        if self._iface and self._pipe_in is not None:
            self._winusb.WinUsb_AbortPipe(self._iface, self._pipe_in)
        if self._reader is not None:
            self._reader.join(1.5)
            self._reader = None
        if self._iface and self._running:
            try:
                self._mode(0, required=False)
            except OSError:
                pass
        if self._iface:
            self._winusb.WinUsb_Free(self._iface)
            self._iface = None
        if self._file:
            self._kernel.CloseHandle(self._file)
            self._file = None


class SocketcanCan:
    def __init__(self, iface):
        import socket
        self._sock = socket.socket(socket.AF_CAN, socket.SOCK_RAW, socket.CAN_RAW)
        self._sock.bind((iface,))

    def send(self, can_id, data):
        self._sock.send(
            struct.pack("=IB3x8s", can_id, len(data), bytes(data).ljust(CAN_DLC, b"\x00"))
        )
        return True

    def close(self):
        self._sock.close()


def _c10_to_raw2(c10):
    raw = int(round(c10 / 5.0))
    if raw < 32:
        raw = 32
    if raw > 60:
        raw = 60
    return raw


def build_climate_status(left_c10, right_c10, fan, auto, ac, recirc, rear, sync, blow):
    """CEM_IPM (0x470) layout from MCU DWARF _c_CGW_CEM_IPM_msgTypeTag."""
    data = bytearray(CAN_DLC)
    left = _c10_to_raw2(left_c10) & 0x3F
    right = _c10_to_raw2(right_c10) & 0x3F
    data[0] = ((right & 0x3F) << 2) | (left & 0x03)
    data[1] = ((left >> 2) << 4) | (fan & 0x0F)
    data[2] = ((1 if recirc else 2) << 6) | ((blow & 0x07) << 2)
    if rear:
        data[3] |= 0x40
    if auto:
        data[5] |= 0x08
    if sync:
        data[5] |= 0x10
    if ac:
        data[5] |= 0x20
    return bytes(data)


class ClimateStatus:
    """Status the climate unit would publish on 0x470. A panel 0x52F freezes the sweep."""

    def __init__(self):
        self._lock = threading.Lock()
        self.left_c10 = 220
        self.right_c10 = 220
        self.fan = 4
        self.auto = False
        self.ac = True
        self.recirc = False
        self.rear = False
        self.sync = False
        self.blow = 0
        self.hold = False
        self.sent = 0
        self._dir = 1
        self._lo = TEMP_MIN_C10
        self._hi = TEMP_MAX_C10
        self._step = DEFAULT_STEP_C10
        self._fixed = False

    def configure(self, temp_c10, lo, hi, step, fixed):
        with self._lock:
            self.left_c10 = temp_c10
            self.right_c10 = temp_c10
            self._lo = lo
            self._hi = hi
            self._step = step
            self._fixed = fixed

    def note_command(self, can_id, data):
        shown = can_id & 0x1FFFFFFF
        if shown != CAN_ID_CLIMATE_SET or (can_id & (CAN_EFF_FLAG | CAN_ERR_FLAG)) or len(data) < 7:
            return
        with self._lock:
            fan = (data[0] >> 4) & 0x0F
            mode = data[0] & 0x07
            if mode <= 4:
                self.blow = mode
            auto_st = (data[4] >> 3) & 0x03
            if auto_st == 1 or auto_st == 2:
                self.auto = auto_st == 2
            elif fan == 0x0F:
                self.auto = True
            if fan <= 7:
                self.fan = fan
                if auto_st not in (1, 2) and fan != 0x0F:
                    self.auto = False
            flags = data[1]
            recirc = flags & 0x03
            if recirc in (1, 2):
                self.recirc = recirc == 1
            ac = (flags >> 4) & 0x03
            if ac in (1, 2):
                self.ac = ac == 2
            rear = (flags >> 6) & 0x03
            if rear in (1, 2):
                self.rear = rear == 2
            left_raw = (data[5] >> 1) & 0x7F
            if 32 <= left_raw <= 60:
                self.left_c10 = left_raw * 5
            right_raw = ((data[6] >> 2) & 0x3F) | ((data[5] & 0x01) << 6)
            if 32 <= right_raw <= 60:
                self.right_c10 = right_raw * 5
            sync = data[6] & 0x03
            if sync in (1, 2):
                self.sync = sync == 2
            if self.sync:
                self.right_c10 = self.left_c10
            self.hold = True

    def _decorate(self):
        n = self.sent
        self.auto = n % 16 == 15
        self.fan = (n // 2) % 8
        self.ac = True
        self.recirc = (n // 4) % 2 == 0
        self.rear = (n // 8) % 2 == 0
        self.blow = (n // 8) % 5
        self.sync = n % 10 == 9 and (n // 10) % 2 == 0
        self.right_c10 = self.left_c10

    def _advance(self):
        nxt = self.left_c10 + self._dir * self._step
        if nxt > self._hi:
            self._dir = -1
            nxt = self.left_c10 + self._dir * self._step
        elif nxt < self._lo:
            self._dir = 1
            nxt = self.left_c10 + self._dir * self._step
        self.left_c10 = nxt
        self.right_c10 = self.left_c10

    def frame(self):
        with self._lock:
            if not self.hold:
                self._decorate()
            data = build_climate_status(
                self.left_c10, self.right_c10, self.fan, self.auto, self.ac,
                self.recirc, self.rear, self.sync, self.blow,
            )
            snap = (
                self.left_c10, self.right_c10, self.fan, self.auto, self.ac,
                self.recirc, self.rear, self.sync, self.blow, self.hold,
            )
            if not self.hold and not self._fixed:
                self._advance()
            self.sent += 1
            return data, snap


def parse_args():
    p = argparse.ArgumentParser(
        description="Фиктивный CAN-климат для стенда esp32-climate-display (статус 0x470)",
        formatter_class=argparse.RawDescriptionHelpFormatter,
    )
    g = p.add_mutually_exclusive_group()
    g.add_argument("--mock", action="store_true", help="консоль, без железа")
    g.add_argument("--gsusb", action="store_true", help="CANable gs_usb (WinUSB, без COM)")
    g.add_argument("--slcan", metavar="PORT", help="slcan-адаптер: COM5 / /dev/ttyACM0")
    g.add_argument("--socketcan", metavar="IFACE", help="Linux SocketCAN: can0")
    p.add_argument("--can-bitrate", type=int, default=500000, help="скорость CAN для gs_usb (500000)")
    p.add_argument("--baud", type=int, default=115200, help="скорость COM slcan (115200)")
    p.add_argument("--interval", type=float, default=1.0, help="период кадров 0x470, с")
    p.add_argument("--start", type=float, default=16.0, help="низ качания, °C")
    p.add_argument("--stop", type=float, default=30.0, help="верх качания, °C")
    p.add_argument("--step", type=float, default=0.5, help="шаг качания, °C")
    p.add_argument("--value", type=float, help="фиксированное значение °C, без качания")
    p.add_argument("--frames", type=int, default=0, help="число кадров 0x470 (0 = бесконечно)")
    p.add_argument("--discovery", action="store_true", help="разово послать прочие известные ID")
    return p.parse_args()


def _on_off(flag):
    return "вкл" if flag else "выкл"


def main():
    global BUS
    args = parse_args()
    BUS = ClimateStatus()
    can = None
    try:
        if args.gsusb:
            can = GsUsbCan(args.can_bitrate)
        elif args.slcan:
            can = SlcanCan(args.slcan, args.baud)
        elif args.socketcan:
            can = SocketcanCan(args.socketcan)
        elif args.mock:
            can = MockCan()
        else:
            print("Транспорт не задан: --mock / --gsusb / --slcan PORT / --socketcan IFACE", file=sys.stderr)
            return 2
    except OSError as exc:
        print(exc, file=sys.stderr)
        return 1

    step = max(DEFAULT_STEP_C10, int(round(args.step * 10)))
    lo = TEMP_MIN_C10 + max(0, (int(round(args.start * 10)) - TEMP_MIN_C10) // step) * step
    hi = TEMP_MIN_C10 + max(0, (int(round(args.stop * 10)) - TEMP_MIN_C10) // step) * step
    if args.value is not None:
        temp_c10 = TEMP_MIN_C10 + max(0, (int(round(args.value * 10)) - TEMP_MIN_C10) // step) * step
    else:
        temp_c10 = lo
    BUS.configure(temp_c10, lo, hi, step, args.value is not None)

    try:
        if args.discovery:
            for did, payload in DEMO_FRAMES:
                if can.send(did, payload):
                    emit("discovery 0x%03X" % did)
                time.sleep(0.05)

        sent = 0
        while args.frames <= 0 or sent < args.frames:
            data, snap = BUS.frame()
            left, right, fan, auto, ac, recirc, rear, sync, blow, hold = snap
            if can.send(CAN_ID_CLIMATE_STATUS, data):
                emit(
                    "TX 0x470 лев %.1f прав %.1f вент %d авто %s A/C %s рецирк %s зад %s sync %s обдув %d%s"
                    % (
                        left / 10.0, right / 10.0, fan, _on_off(auto), _on_off(ac),
                        _on_off(recirc), _on_off(rear), _on_off(sync), blow,
                        "  держим команду" if hold else "",
                    )
                )
            sent += 1
            time.sleep(args.interval)
    except KeyboardInterrupt:
        pass
    except OSError as exc:
        print(exc, file=sys.stderr)
        return 1
    finally:
        if can is not None:
            can.close()
    return 0


if __name__ == "__main__":
    sys.exit(main())
