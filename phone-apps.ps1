# Builds the Android app into the folder builds, from the same screens as the desktop version. iOS needs a Mac; GitHub builds it, see docs\mobile.md.
$ErrorActionPreference = 'Stop'
if (-not $env:ANDROID_HOME) { $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk" }
if (-not (Test-Path $env:ANDROID_HOME)) { Write-Host 'The Android SDK is missing. Install Android Studio and start it once.' -ForegroundColor Yellow; exit 1 }
# Every build needs a higher number than the one before, or Android refuses the update.
$env:BUILD_NUMBER = [int][math]::Floor(((Get-Date).ToUniversalTime() - [datetime]'2026-01-01').TotalMinutes)
Push-Location "$PSScriptRoot\frontend"
try {
    if (-not (Test-Path node_modules\@capacitor)) { npm ci; if ($LASTEXITCODE -ne 0) { exit 1 } }
    npm run build; if ($LASTEXITCODE -ne 0) { exit 1 }
    npx cap sync android; if ($LASTEXITCODE -ne 0) { exit 1 }
    # Without the signing key a test version is built, which cannot replace a signed one on a phone.
    $kind = if (Test-Path android\keystore.properties) { 'release' } else { 'debug' }
    Push-Location android; .\gradlew.bat ":app:assemble$kind" --console=plain; $built = $LASTEXITCODE; Pop-Location
    if ($built -ne 0) { exit 1 }
    # Inside OneDrive the build output is kept in a local folder; see frontend\android\build.gradle.
    $out = if ($PSScriptRoot -like '*OneDrive*') { "$env:LOCALAPPDATA\FootballDirector\android\app" } else { 'android\app\build' }
    New-Item -ItemType Directory -Force "$PSScriptRoot\builds" | Out-Null
    Copy-Item "$out\outputs\apk\$kind\app-$kind.apk" "$PSScriptRoot\builds\FootballDirector.apk" -Force
    Write-Host "Ready: $PSScriptRoot\builds\FootballDirector.apk" -ForegroundColor Green
} finally { Pop-Location }
