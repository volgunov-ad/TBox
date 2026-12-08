# Flash Waveshare ESP32-S3-Touch-LCD-7. Launch: Прошить.cmd [COMx] (calls this ASCII-named script)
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
$need = @(
    "bootloader.bin",
    "partition-table.bin",
    "ota_data_initial.bin",
    "climate-display.bin"
)
foreach ($name in $need) {
    if (-not (Test-Path -LiteralPath (Join-Path $PSScriptRoot $name))) {
        Write-Host "Нет файла $name в этой папке."
        exit 1
    }
}

$port = $null
if ($args.Count -ge 1 -and $args[0]) {
    $port = $args[0]
}

Write-Host "Климат-дисплей, ESP32-S3, esptool 5.6.0"
if ($port) {
    Write-Host "Порт: $port"
} else {
    Write-Host "Порт не задан: esptool возьмёт единственный адаптер."
}
Write-Host ""

$prefix = @(
    "--chip", "esp32s3",
    "-b", "460800",
    "--before", "default-reset",
    "--after", "hard-reset"
)
if ($port) {
    $prefix = @(
        "--chip", "esp32s3",
        "-p", $port,
        "-b", "460800",
        "--before", "default-reset",
        "--after", "hard-reset"
    )
}
$write = @(
    "write-flash",
    "--flash-mode", "dio",
    "--flash-size", "16MB",
    "--flash-freq", "80m",
    "0x0", (Join-Path $PSScriptRoot "bootloader.bin"),
    "0x8000", (Join-Path $PSScriptRoot "partition-table.bin"),
    "0xf000", (Join-Path $PSScriptRoot "ota_data_initial.bin"),
    "0x20000", (Join-Path $PSScriptRoot "climate-display.bin")
)

& $tool @prefix @write
$code = $LASTEXITCODE
Write-Host ""
if ($code -ne 0) {
    Write-Host "Прошивка не записалась, код $code."
    Write-Host "Отключите USB на несколько секунд, зажмите BOOT, подключите кабель, отпустите BOOT."
    Write-Host "Если портов несколько, укажите нужный: Прошить.cmd COM5"
    exit $code
}
Write-Host "Готово. После старта приложения этот USB переключается на CAN и пропадает из системы."
exit 0
