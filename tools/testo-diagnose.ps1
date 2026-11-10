<#
.SYNOPSIS
    Testo Smart -yhteyden diagnostiikka R1 Mittari -sovellukselle.

.DESCRIPTION
    Työkalulla voidaan tarkistaa Testo Smart -palvelimen yhteys ilman
    tablettia:

      - Odottaa discovery-broadcastia (UDP 53955) ja näyttää iPhonen IP:n
      - Kerää live values -broadcastia (UDP 53957)
      - Hakee live-datan annetusta IP-osoitteesta (HTTP 54000)
      - Ellisimoi Testo Smart -palvelinta (testiä varten omaa sovellusta varten)

.EXAMPLE
    .\testo-diagnose.ps1
    Odottaa 10 s discovery-broadcastia.

.EXAMPLE
    .\testo-diagnose.ps1 -Ip 192.168.178.34
    Hakee live-datan iPhonen osoitteesta.

.EXAMPLE
    .\testo-diagnose.ps1 -Serve
    Käynnistää testipalvelimen porttiin 54000 (tabletilla anna IP 127.0.0.1).
#>
param(
    [int]$Seconds = 10,
    [string]$Ip = "",
    [switch]$Serve
)

$ErrorActionPreference = 'Stop'

function Show-Discovery {
    param([int]$Duration)

    Write-Host ""
    Write-Host "=== Kuunnellaan discovery-broadcastia (UDP 53955) $Duration s ===" -ForegroundColor Cyan
    Write-Host "Käynnistä Testo Smart iPhone 16:ssa ja anna sille Paikallinen verkkosuojaus."
    Write-Host ""

    $udp = New-Object System.Net.Sockets.UdpClient(53955)
    $udp.Client.ReceiveTimeout = 1000
    $deadline = (Get-Date).AddSeconds($Duration)
    $found = @{}

    while ((Get-Date) -lt $deadline) {
        if ($udp.Available -gt 0) {
            $remote = New-Object System.Net.IPEndPoint([System.Net.IPAddress]::Any, 0)
            $bytes = $udp.Receive([ref]$remote)
            $json = [System.Text.Encoding]::UTF8.GetString($bytes)
            try {
                $obj = $json | ConvertFrom-Json
                $host_ = $obj.HttpServerIPv4
                Write-Host "  Lähettäjä $($remote.Address): $($obj.DeviceId) $($obj.AppVersion) -> HTTP osoite $host_" -ForegroundColor Green
                if ($host_) { $found[$host_] = $true }
            } catch {
                Write-Host "  Viesti (ei JSON): $json"
            }
        } else {
            Start-Sleep -Milliseconds 100
        }
    }
    $udp.Close()

    if ($found.Count -gt 0) {
        Write-Host ""
        Write-Host "Löytyi:" -ForegroundColor Green
        $found.Keys | ForEach-Object { Write-Host "  http://$($_):54000/api/data/live" }
        return $found.Keys | Select-Object -First 1
    }

    Write-Host ""
    Write-Host "Ei broadcastia saatu. Syyt:" -ForegroundColor Yellow
    Write-Host "  - Testo Smart ei ole etualanalla iPhone 16:ssa"
    Write-Host "  - Paikallinen verkkosuojaus -lupa puuttuu iPhonesta"
    Write-Host "  - wLAN estaa broadcastit (kokeile -Ip ja syötä IP käsin)"
    return $null
}

function Get-LiveData {
    param([string]$Address)

    $url = "http://${Address}:54000/api/data/live"
    Write-Host ""
    Write-Host "=== GET $url ===" -ForegroundColor Cyan

    try {
        $response = Invoke-WebRequest -Uri $url -TimeoutSec 5 -UseBasicParsing
        Write-Host "HTTP $($response.StatusCode)" -ForegroundColor Green

        # Testo palauttaa UTF-8 -JSONia ilman charset-merkintää, joten
        # PowerShell purkaisi sen oletuksena Latin-1:na. Puretaan itse.
        $text = [System.Text.Encoding]::UTF8.GetString($response.RawContentStream.ToArray())
        $obj = $text | ConvertFrom-Json
        foreach ($prop in $obj.PSObject.Properties) {
            if ($prop.Name -eq "AppVersion") {
                Write-Host "  Testo Smart versio $($prop.Value)"
                continue
            }
            $p = $prop.Value
            $values = @()
            foreach ($v in $p.PSObject.Properties) {
                if ($v.Name -ne "Serial" -and $v.Name -ne "DeviceId") {
                    $values += "$($v.Name) = $($v.Value)"
                }
            }
            Write-Host "  [$($p.DeviceId)] $($p.Serial): $($values -join ', ')" -ForegroundColor Green
        }
        return $true
    } catch {
        Write-Host "Virhe: $($_.Exception.Message)" -ForegroundColor Red
        return $false
    }
}

function Start-FakeTesto {
    $degree = [char]0x00B0
    $body = '{"40123456":{"DeviceId":"T115i","Serial":"40123456","Temperature":"21.4' +
            $degree + 'C"},' +
            '"51234567":{"DeviceId":"T549i","Serial":"51234567","DifferentialPressure":"12.35hPa"},' +
            '"AppVersion":"33.1.0"}'
    $bodyBytes = [System.Text.Encoding]::UTF8.GetBytes($body)

    $listener = New-Object System.Net.Sockets.TcpListener([System.Net.IPAddress]::Any, 54000)
    $listener.Start()

    Write-Host ""
    Write-Host "=== Testipalvelin käyttää porttia 54000 ===" -ForegroundColor Cyan
    Write-Host "Tabletilla: Yhteydet -> Testo Smart -lähde -> IP 127.0.0.1 -> Yhdistä"
    Write-Host "Paine Ctrl+C lopettaa." -ForegroundColor Yellow

    while ($true) {
        $client = $listener.AcceptTcpClient()
        $stream = $client.GetStream()
        $reader = New-Object System.IO.StreamReader($stream)

        # Lue pyyntorivi ja otsakkeet.
        $null = $reader.ReadLine()
        while (($line = $reader.ReadLine()) -ne "" -and $line -ne $null) { }

        $header = "HTTP/1.1 200 OK`r`nContent-Type: application/json; charset=utf-8`r`n" +
                  "Content-Length: $($bodyBytes.Length)`r`nConnection: close`r`n`r`n"
        $headerBytes = [System.Text.Encoding]::ASCII.GetBytes($header)
        $stream.Write($headerBytes, 0, $headerBytes.Length)
        $stream.Write($bodyBytes, 0, $bodyBytes.Length)
        $stream.Flush()

        $client.Close()
    }
}

if ($Serve) {
    Start-FakeTesto
    exit
}

if ($Ip) {
    $ok = Get-LiveData -Address $Ip
    if (-not $ok) { exit 1 }
    exit 0
}

$found = Show-Discovery -Duration $Seconds
if ($found) {
    Write-Host ""
    Write-Host "Haetaan live-dataa osoitteesta $found ..." -ForegroundColor Cyan
    Get-LiveData -Address $found | Out-Null
}
