# Flash companion ESP32-S3-DevKitC-1. Launch: Прошить.cmd [COMx] [бод] (calls this ASCII-named script)
$ErrorActionPreference = "Stop"
Set-Location -LiteralPath $PSScriptRoot

# Shared Windows esptool: firmware/esptool.exe (not duplicated next to the bins).
$tool = Join-Path $PSScriptRoot "..\..\esptool.exe"
if (-not (Test-Path -LiteralPath $tool)) {
    Write-Host "Нет файла esptool.exe в firmware\ (ожидался $tool)."
    exit 1
}
foreach ($name in @("bootloader.bin", "partition-table.bin", "ota_data_initial.bin", "companion.bin")) {
    if (-not (Test-Path -LiteralPath (Join-Path $PSScriptRoot $name))) {
        Write-Host "Нет файла $name в этой папке."
        exit 1
    }
}

$port = $null
$baud = "460800"
if ($args.Count -ge 1 -and $args[0]) { $port = $args[0] }
if ($args.Count -ge 2 -and $args[1]) { $baud = $args[1] }

Write-Host "Компаньон ESP32-S3, esptool 5.6.0"
Write-Host "Кабель должен быть в разъёме USB-UART, не в native USB."
if ($port) {
    Write-Host "Порт: $port, скорость $baud"
} else {
    Write-Host "Порт не задан: esptool возьмёт единственный адаптер. Скорость $baud"
}
Write-Host ""

$prefix = @(
    "--chip", "esp32s3",
    "-b", $baud,
    "--before", "default-reset",
    "--after", "hard-reset"
)
if ($port) {
    $prefix = @(
        "--chip", "esp32s3",
        "-p", $port,
        "-b", $baud,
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
    "0x20000", (Join-Path $PSScriptRoot "companion.bin")
)

& $tool @prefix @write
$code = $LASTEXITCODE
Write-Host ""
if ($code -ne 0) {
    Write-Host "Прошивка не записалась, код $code."
    Write-Host "Зажмите BOOT, коротко нажмите RESET, отпустите BOOT и запустите снова."
    Write-Host "Если портов несколько: Прошить.cmd COM5. Если связь рвётся: Прошить.cmd COM5 115200"
    exit $code
}
Write-Host "Готово. Для работы с головным устройством кабель переставьте в разъём ESP32-S3 USB."
exit 0
