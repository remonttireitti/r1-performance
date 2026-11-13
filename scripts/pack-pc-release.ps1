# R1 Mittari PC:n julkaisuarkistin.
#
# Pakkaa windows\dist-kansion yhdeksi zipiksi julkaisua varten. Zip sisältää
# kansion sisällön ilman kansiorakennetta, joten purettu "R1 Mittari PC.exe"
# käynnistyy suoraan.
#
# Käyttö:
#   powershell -NoProfile -ExecutionPolicy Bypass -File scripts\pack-pc-release.ps1 1.0.35
#
# Zip syntyy release-kansioon, joka on versionhallinnan ulkopuolella. Sama
# zip-tiedostoa ei ylikirjoiteta, joten vanha julkaisu säilyy ennallaan.

param([string]$Version = '1.0.35')

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$src = 'C:\Users\Administrator\projects\r1-performance\windows\dist'
$zip = "C:\Users\Administrator\projects\r1-performance\release\R1-Mittari-PC-$Version-portable.zip"
if (Test-Path -LiteralPath $zip) {
    throw "Zip on jo olemassa: $zip"
}
$files = Get-ChildItem -LiteralPath $src -File | Sort-Object Name
$archive = [System.IO.Compression.ZipFile]::Open($zip, [System.IO.Compression.ZipArchiveMode]::Create)
foreach ($file in $files) {
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
        $archive,
        $file.FullName,
        $file.Name,
        [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
}
$archive.Dispose()
$item = Get-Item $zip
Write-Output ("{0} {1:N0} B" -f $item.Name, $item.Length)
Write-Output ("sha256 " + (Get-FileHash $zip -Algorithm SHA256).Hash)
