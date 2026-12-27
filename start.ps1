# Starts Football Director: database, backend and frontend. Close with Ctrl+C.
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
docker info --format '{{.ServerVersion}}' *> $null
if ($LASTEXITCODE -ne 0) { Write-Host 'Docker Desktop is not running. Start it, wait until it is ready, and run this script again.' -ForegroundColor Yellow; exit 1 }
docker compose up -d --wait
if ($LASTEXITCODE -ne 0) { exit 1 }
# Careers made before the European leagues were added stay untouched in the database 'football'.
$world = 'football_leagues'
$known = docker exec football-director-db psql -U football -d postgres -Atc "select 1 from pg_database where datname = '$world'"
if ($known -ne '1') { docker exec football-director-db createdb -U football $world; if ($LASTEXITCODE -ne 0) { exit 1 } }
$env:DB_URL = "jdbc:postgresql://localhost:5433/${world}?reWriteBatchedInserts=true"
if (-not (Test-Path frontend\node_modules)) { Push-Location frontend; npm ci; Pop-Location }
# Pictures that are already there are kept, so an interrupted download continues at the next start.
$pictures = Start-Process node -ArgumentList 'data\tools\media.mjs' -PassThru -WindowStyle Hidden
Push-Location backend; .\gradlew.bat :app:bootJar -q; $built = $LASTEXITCODE; Pop-Location
if ($built -ne 0) { Write-Host 'The backend did not build. See the messages above.' -ForegroundColor Red; exit 1 }
# Inside OneDrive the build output is kept in a local folder; see backend\build.gradle.kts.
$out = if ($PSScriptRoot -like '*OneDrive*') { "$env:LOCALAPPDATA\FootballDirector\build\app\libs" } else { 'backend\app\build\libs' }
$jar = Get-ChildItem "$out\app-*.jar" | Where-Object Name -notlike '*plain*' | Select-Object -First 1
$backend = Start-Process java -ArgumentList '-jar', "`"$($jar.FullName)`"" -PassThru -NoNewWindow
try {
    for ($i = 0; $i -lt 90; $i++) {
        if ($backend.HasExited) { Write-Host 'The backend stopped. Is another copy already using port 8080?' -ForegroundColor Red; exit 1 }
        try { Invoke-RestMethod http://localhost:8080/actuator/health -TimeoutSec 2 | Out-Null; break } catch { Start-Sleep 1 }
    }
    Write-Host 'Open http://localhost:5173 in Chrome or Edge.' -ForegroundColor Green
    Push-Location frontend; npm run dev; Pop-Location
} finally { foreach ($p in $backend, $pictures) { if (-not $p.HasExited) { Stop-Process -Id $p.Id } } }
