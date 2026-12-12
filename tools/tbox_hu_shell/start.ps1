param(
    [string]$Hu = "192.168.1.128:5555",
    [int]$Port = 8700,
    [int]$ProcId = 0,
    [string]$Jbr = "",
    [string]$MonitorPkg = "vad.dashing.tbox"
)

$ErrorActionPreference = "Stop"

# Pick a JDK with com.sun.jdi (JBR of Android Studio by default).
if (-not $Jbr) {
    $cands = @(
        "C:\Program Files\Android\Android Studio\jbr",
        "C:\Program Files\Android\Android Studio\jre"
    )
    foreach ($c in $cands) {
        if (Test-Path (Join-Path $c "bin\javac.exe")) { $Jbr = $c; break }
    }
}
if (-not $Jbr) { $Jbr = $env:JAVA_HOME }
if (-not ($Jbr -and (Test-Path (Join-Path $Jbr "bin\javac.exe")))) {
    Write-Error "No JDK with javac found. Pass -Jbr <path to JBR/JDK>."
}
$javac = Join-Path $Jbr "bin\javac.exe"
$java = Join-Path $Jbr "bin\java.exe"
Write-Host "JDK: $Jbr"

# Prefer the adb server that already owns the JDWP forward port; otherwise
# use D:\Tools\platform-tools, falling back to PATH.
$adbs = @("D:\Tools\platform-tools\adb.exe",
          (Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe")) |
        Where-Object { Test-Path $_ }
if (-not $adbs) { $adbs = @((Get-Command adb).Source) }

function AdbList($adb) {
    & $adb forward --list 2>$null
}

$owner = $null
foreach ($adb in $adbs) {
    & $adb start-server 2>$null | Out-Null
    $lst = AdbList $adb
    if ($lst -match [regex]::Escape("tcp:$Port")) { $owner = $adb; break }
}
if (-not $owner) { $owner = $adbs[0] }
Write-Host "adb server owning port ${Port}: $owner"

& $owner connect $Hu | Out-Null
Start-Sleep -Seconds 2
$old = AdbList $owner
if ($old -and ($old -match [regex]::Escape("tcp:$Port"))) {
    $null = & $owner -s $Hu forward --remove "tcp:$Port" 2>$null
    $global:LASTEXITCODE = 0
}

if (-not $ProcId -or $ProcId -le 0) {
    $ps = @(& $owner -s $Hu shell "ps -A -o PID,NAME | grep $MonitorPkg | grep -v grep") |
        ForEach-Object { [string]$_ }
    if (-not $ps) { Write-Error "Process $MonitorPkg not found on $Hu" }
    $ProcId = [int](($ps[0] -split '\s+')[0])
}
Write-Host "Monitor pid: $ProcId"

# jdwp:<pid> must be set by the server that owns the port.
& $owner -s $Hu forward "tcp:$Port" "jdwp:$ProcId"
$lst = AdbList $owner
if (-not ($lst -match [regex]::Escape("tcp:$Port"))) {
    Write-Error "Forward tcp:$Port not registered by $owner"
}
Write-Host "Forward: $lst"

$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$classes = Join-Path ([IO.Path]::GetTempPath()) "rufp\tbox_hu_shell\classes"
New-Item -ItemType Directory -Force -Path $classes | Out-Null
& $javac -encoding UTF-8 -d $classes (Join-Path $here "JdiUsb3.java")
if ($LASTEXITCODE -ne 0) { Write-Error "javac failed" }

& $java -cp $classes JdiUsb3 $Port
