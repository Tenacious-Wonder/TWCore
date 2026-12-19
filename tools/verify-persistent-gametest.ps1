param(
    [string]$GradleArgs = "--no-daemon --console=plain"
)
$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot
Push-Location $project
try {
    Write-Host '=== Persistent GameTest pass 1 ===' -ForegroundColor Cyan
    & .\gradlew.bat runGameTestServer --no-daemon --console=plain
    if ($LASTEXITCODE -ne 0) { throw "First GameTest run failed: $LASTEXITCODE" }

    Write-Host '=== Persistent GameTest pass 2 (same run/world directory) ===' -ForegroundColor Cyan
    & .\gradlew.bat runGameTestServer --no-daemon --console=plain
    if ($LASTEXITCODE -ne 0) { throw "Second GameTest run failed: $LASTEXITCODE" }

    Write-Host 'Both consecutive GameTest server runs completed.' -ForegroundColor Green
}
finally { Pop-Location }
