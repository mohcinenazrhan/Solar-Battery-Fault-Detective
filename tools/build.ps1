# Test, build, lint and optionally install. Run from PowerShell (Git Bash breaks on the & in the path).
# usage: .\tools\build.ps1 [-Device <adb id>] [-Quick]   (-Quick skips lint)
param([string]$Device = "", [switch]$Quick)
$ErrorActionPreference = "Stop"
Set-Location (Join-Path $PSScriptRoot "..")
$tasks = @(":app:testDebugUnitTest", ":app:assembleDebug")
if (-not $Quick) { $tasks += ":app:lintDebug" }
& .\gradlew.bat --offline @tasks -q
if ($LASTEXITCODE -ne 0) { Write-Host "BUILD FAILED (see app/build/reports)"; exit $LASTEXITCODE }
Write-Host "Build OK"
if ($Device) {
    $adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
    & $adb -s $Device install -r app\build\outputs\apk\debug\app-debug.apk
    & $adb -s $Device shell am start -n com.solarfaultdetective.game/.app.MainActivity | Out-Null
}
