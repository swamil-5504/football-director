# Starts Football Director so that friends on the same Wi-Fi can join. Close with Ctrl+C.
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
Push-Location frontend; if (-not (Test-Path node_modules)) { npm ci }; npm run build; $web = $LASTEXITCODE; Pop-Location
if ($web -ne 0) { Write-Host 'The screens did not build. See the messages above.' -ForegroundColor Red; exit 1 }
Push-Location backend; .\gradlew.bat :app:bootJar -q; $built = $LASTEXITCODE; Pop-Location
if ($built -ne 0) { Write-Host 'The backend did not build. See the messages above.' -ForegroundColor Red; exit 1 }
$out = if ($PSScriptRoot -like '*OneDrive*') { "$env:LOCALAPPDATA\FootballDirector\build\app\libs" } else { 'backend\app\build\libs' }
$jar = Get-ChildItem "$out\app-*.jar" | Where-Object Name -notlike '*plain*' | Select-Object -First 1
$env:WEB_DIR = Join-Path $PSScriptRoot 'frontend\dist'
Write-Host 'If Windows asks, allow access on private networks only. Never do this on a public Wi-Fi.' -ForegroundColor Yellow
Write-Host 'You play at http://localhost:8080. The Friends page shows the address and code for the others.' -ForegroundColor Green
# The network with a way to the internet is the one phones are in; other adapters have addresses too.
$home4 = Get-NetIPConfiguration | Where-Object { $_.IPv4DefaultGateway -and $_.NetAdapter.Status -eq 'Up' } | ForEach-Object { $_.IPv4Address.IPAddress } | Select-Object -First 1
if ($home4) { Write-Host "Phones on the same Wi-Fi: type $home4 in the app, or open http://${home4}:8080 in the phone's browser." -ForegroundColor Green }
java -jar $jar.FullName --server.address=0.0.0.0
