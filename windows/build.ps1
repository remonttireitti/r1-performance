param([string]$LiveHost = '')
$ErrorActionPreference = 'Stop'
$dotnet = 'C:\Program Files\dotnet\dotnet.exe'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$testArgs = @('run', '--project', (Join-Path $root 'R1.Tests\R1.Tests.csproj'), '-c', 'Release', '--')
if ($LiveHost) { $testArgs += @('--live', $LiveHost) }
& $dotnet @testArgs
if ($LASTEXITCODE -ne 0) { throw 'R1 PC tests failed' }
& $dotnet publish (Join-Path $root 'R1.Mittari.PC\R1.Mittari.PC.csproj') -c Release -r win-x64 --self-contained true -p:PublishSingleFile=true -p:IncludeNativeLibrariesForSelfExtract=true -p:EnableCompressionInSingleFile=true -p:EnableWindowsTargeting=true -p:DebugType=None -p:DebugSymbols=false -o (Join-Path $root 'dist')
if ($LASTEXITCODE -ne 0) { throw 'R1 PC publish failed' }
Write-Host ('Ready: ' + (Join-Path $root 'dist\R1 Mittari PC.exe'))
