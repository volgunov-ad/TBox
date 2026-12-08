# Flash ESP32 relay over UART. Launch: Прошить.cmd [COMx] [бод] (calls this ASCII-named script)
# Плата без автосброса: перемычка I0—GND и Reset вручную, до и после записи.
$ErrorActionPreference = "Stop"
Set-Location -LiteralPath $PSScriptRoot

# Prefer a copy next to this script; otherwise shared firmware/esptool.exe.
$toolLocal = Join-Path $PSScriptRoot "esptool.exe"
$toolShared = Join-Path $PSScriptRoot "..\..\esptool.exe"
if (Test-Path -LiteralPath $toolLocal) {
    $tool = $toolLocal
} elseif (Test-Path -LiteralPath $toolShared) {
    $tool = $toolShared
} else {
    Write-Host "Нет esptool.exe рядом со скриптом и в firmware\ ($toolShared)."
    exit 1
}
foreach ($name in @("bootloader.bin", "partition-table.bin", "relay.bin")) {
    if (-not (Test-Path -LiteralPath (Join-Path $PSScriptRoot $name))) {
        Write-Host "Нет файла $name в этой папке."
        exit 1
    }
}

$port = $null
$baud = "460800"
if ($args.Count -ge 1 -and $args[0]) { $port = $args[0] }
if ($args.Count -ge 2 -and $args[1]) { $baud = $args[1] }

Write-Host "Реле ESP32, esptool 5.6.0. Скрипт плату сам не сбрасывает."
Write-Host ""
Write-Host "Сейчас, до нажатия Enter:"
Write-Host "  1. USB-UART: TX переходника -> RX платы, RX переходника -> TX платы, GND общий."
Write-Host "  2. Поставьте перемычку I0 (IO0 / GPIO0) -- GND."
Write-Host "  3. Нажмите Reset на плате (или снимите и снова подайте питание)."
Write-Host "Перемычку не снимайте, пока запись не закончится."
Write-Host ""
if ($port) {
    Write-Host "Порт: $port, скорость $baud"
} else {
    Write-Host "Порт не задан: esptool возьмёт единственный адаптер. Скорость $baud"
}
Read-Host "Плата уже в загрузчике. Нажмите Enter"

$prefix = @("--chip", "esp32", "-b", $baud, "--before", "no-reset", "--after", "no-reset")
if ($port) {
    $prefix = @("--chip", "esp32", "-p", $port, "-b", $baud, "--before", "no-reset", "--after", "no-reset")
}
$write = @(
    "write-flash",
    "--flash-mode", "dio",
    "--flash-size", "4MB",
    "--flash-freq", "40m",
    "0x1000", (Join-Path $PSScriptRoot "bootloader.bin"),
    "0x8000", (Join-Path $PSScriptRoot "partition-table.bin"),
    "0x10000", (Join-Path $PSScriptRoot "relay.bin")
)

& $tool @prefix @write
$code = $LASTEXITCODE
Write-Host ""
if ($code -ne 0) {
    Write-Host "Прошивка не записалась, код $code."
    Write-Host "Перемычка должна стоять именно в момент Reset. Проверьте TX/RX и общий GND."
    Write-Host "Если связь рвётся: Прошить.cmd COM5 115200"
    exit $code
}
Write-Host "Запись закончена. Снимите перемычку I0--GND и нажмите Reset вручную."
Write-Host "Пока перемычка стоит, после Reset плата снова останется в загрузчике."
exit 0
