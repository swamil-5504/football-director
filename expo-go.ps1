# Tries the game on an iPhone with the app Expo Go: scan the QR code with the iPhone's camera. Close with Ctrl+C.
$ErrorActionPreference = 'Stop'
$wifi = Get-NetIPConfiguration | Where-Object { $_.IPv4DefaultGateway -and $_.NetAdapter.Status -eq 'Up' } | ForEach-Object { $_.IPv4Address.IPAddress } | Select-Object -First 1
if (-not $wifi) { Write-Host 'This computer is not connected to a network.' -ForegroundColor Yellow; exit 1 }
# The game itself gets its own window, unless it is running already.
try { Invoke-RestMethod http://localhost:8080/actuator/health -TimeoutSec 2 | Out-Null; Write-Host 'The game is running already. If the phone cannot reach it, close it and start this script again.' }
catch { Start-Process powershell -ArgumentList '-NoExit', '-ExecutionPolicy', 'Bypass', '-File', "`"$PSScriptRoot\friends.ps1`"" }
Push-Location "$PSScriptRoot\expo-go"
try {
    if (-not (Test-Path node_modules\expo)) { npm ci; if ($LASTEXITCODE -ne 0) { exit 1 } }
    # Otherwise Expo may choose the address of a virtual adapter, which no phone can reach.
    $env:REACT_NATIVE_PACKAGER_HOSTNAME = $wifi
    Write-Host 'Wait until the other window says "Started DirectorApplication". Then scan the code.' -ForegroundColor Green
    npx expo start --go --lan
} finally { Pop-Location }
