<#
.SYNOPSIS
    Asentaa R1 Mittari -sovelluksen Android-laitteelle adb:n kautta.

.DESCRIPTION
    Odottaa ensin, että laite hyväksyy adb-avaimen (tablettin ruudulla pitää
    painaa "Salli USB-vianmääritys" / "Allow USB debugging"), ja asentaa sitten
    annetun APK:n.

.EXAMPLE
    .\install-tablet.ps1
    Asentaa legacy-APK:n (Galaxy Tab 3, Android 4.4).

.EXAMPLE
    .\install-tablet.ps1 -Apk ..\android\app\build\outputs\apk\release\app-release.apk
    Asentaa modernin version (Android 8+).
#>
param(
    [string]$Apk = "",
    [int]$WaitSeconds = 120
)

$ErrorActionPreference = 'Stop'

$adb = "C:\Users\Administrator\tools\android-sdk\platform-tools\adb.exe"
if (-not (Test-Path $adb)) {
    Write-Host "adb ei löydy: $adb" -ForegroundColor Red
    exit 1
}

if (-not $Apk) {
    $legacy = "C:\Users\Administrator\projects\r1-performance\android\legacy\build\outputs\apk\release\legacy-release.apk"
    $modern = "C:\Users\Administrator\projects\r1-performance\android\app\build\outputs\apk\release\app-release.apk"
    $Apk = if (Test-Path $legacy) { $legacy } else { $modern }
}

if (-not (Test-Path $Apk)) {
    Write-Host "APK: $Apk ei loytynyt. Aja ensin: .\gradlew.bat :legacy:assembleRelease" -ForegroundColor Red
    exit 1
}

Write-Host "Odotetaan laitetta..." -ForegroundColor Cyan
$deadline = (Get-Date).AddSeconds($WaitSeconds)
$serial = $null

while ((Get-Date) -lt $deadline) {
    $lines = & $adb devices | Select-Object -Skip 1 | Where-Object { $_.Trim() -ne "" }
    foreach ($line in $lines) {
        $parts = $line -split "\s+"
        if ($parts.Count -ge 2) {
            if ($parts[1] -eq "device") {
                $serial = $parts[0]
                break
            } elseif ($parts[1] -eq "unauthorized") {
                Write-Host "  Laite $($parts[0]) odottaa valintaa - hyvaksy tabletilla." -ForegroundColor Yellow
            }
        }
    }
    if ($serial) { break }
    Start-Sleep -Seconds 2
}

if (-not $serial) {
    Write-Host ""
    Write-Host "Laite ei muuttunut valtukseksi." -ForegroundColor Red
    Write-Host "Tabletilla: etu -> Asetukset -> Sovellukset -> Kehittajasetukset ->"
    Write-Host "USB-vianmääritys ON, ja sitten hyvaksy 'Salli USB-vianmääritys' -ikkuna."
    exit 2
}

Write-Host "Laite $serial valtuutettu. Asennetaan..." -ForegroundColor Cyan
& $adb -s $serial install -r $Apk
$code = $LASTEXITCODE

if ($code -eq 0) {
    Write-Host "Asennus onnistui." -ForegroundColor Green
} else {
    Write-Host "Asennus epaonnistui (exit $code)." -ForegroundColor Red
    Write-Host "Vaihtoehto: kopioi APK muistitikulle ja avaa se tabletilla."
}
exit $code
