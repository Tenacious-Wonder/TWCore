$ErrorActionPreference = 'Stop'

$ProjectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
Set-Location $ProjectRoot

$ReportDir = Join-Path $ProjectRoot 'build\alignment-verification'
New-Item -ItemType Directory -Force -Path $ReportDir | Out-Null
$LogFile = Join-Path $ReportDir 'verification.log'
$SummaryFile = Join-Path $ReportDir 'verification-summary.json'
Remove-Item $LogFile -Force -ErrorAction SilentlyContinue

function Write-Section([string]$Message) {
    $line = "`r`n========== $Message ==========`r`n"
    Write-Host $line -ForegroundColor Cyan
    Add-Content -Path $LogFile -Value $line
}

# Use Java 17 for Minecraft 1.20.1. This only changes this PowerShell process.
$JavaHomeValid = $false
if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\javac.exe'))) {
    $versionText = (& (Join-Path $env:JAVA_HOME 'bin\java.exe') -version 2>&1 | Out-String)
    if ($versionText -match 'version "17\.') { $JavaHomeValid = $true }
}

if (-not $JavaHomeValid) {
    $roots = @(
        (Join-Path $ProjectRoot '..\.gradle-home\jdks'),
        (Join-Path $env:USERPROFILE '.jdks'),
        'C:\Program Files\Eclipse Adoptium',
        'C:\Program Files\Java',
        'D:\APP\java'
    )

    $found = $null
    foreach ($root in $roots) {
        if (-not (Test-Path $root)) { continue }
        $candidates = Get-ChildItem $root -Directory -Recurse -ErrorAction SilentlyContinue |
            Sort-Object FullName
        foreach ($candidate in $candidates) {
            $javac = Join-Path $candidate.FullName 'bin\javac.exe'
            $java = Join-Path $candidate.FullName 'bin\java.exe'
            if ((Test-Path $javac) -and (Test-Path $java)) {
                $versionText = (& $java -version 2>&1 | Out-String)
                if ($versionText -match 'version "17\.') {
                    $found = $candidate.FullName
                    break
                }
            }
        }
        if ($found) { break }
    }

    if (-not $found) {
        throw '未找到 Java 17 JDK。请先安装 JDK 17，或在当前 PowerShell 设置正确的 JAVA_HOME。'
    }

    $env:JAVA_HOME = $found
}

$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$javaVersion = (& java -version 2>&1 | Out-String).Trim()
if ($javaVersion -notmatch 'version "17\.') {
    throw "当前 Java 不是 Java 17：`n$javaVersion"
}

Write-Section '环境'
Write-Host "Project: $ProjectRoot"
Write-Host "JAVA_HOME: $env:JAVA_HOME"
Write-Host $javaVersion
Add-Content -Path $LogFile -Value "Project: $ProjectRoot`r`nJAVA_HOME: $env:JAVA_HOME`r`n$javaVersion"

$results = [ordered]@{
    project = $ProjectRoot
    javaHome = $env:JAVA_HOME
    javaVersion = $javaVersion
    tasks = @()
    unitTests = $null
    artifacts = @()
    completedAt = (Get-Date).ToString('o')
}

$buildSucceeded = $true
foreach ($task in @('test', 'build')) {
    Write-Section "Gradle $task"
    & .\gradlew.bat $task --no-daemon --console=plain 2>&1 | Tee-Object -FilePath $LogFile -Append
    $exitCode = $LASTEXITCODE
    $results.tasks += [ordered]@{ name = $task; exitCode = $exitCode }
    if ($exitCode -ne 0) {
        $buildSucceeded = $false
        Write-Host "Gradle $task failed with exit code $exitCode" -ForegroundColor Red
        break
    }
}

if ($buildSucceeded) {
    Write-Section 'Forge GameTests'
    & .\gradlew.bat runGameTestServer --no-daemon --console=plain 2>&1 | Tee-Object -FilePath $LogFile -Append
    $exitCode = $LASTEXITCODE
    $results.tasks += [ordered]@{ name = 'runGameTestServer'; exitCode = $exitCode }
}

$testDir = Join-Path $ProjectRoot 'build\test-results\test'
if (Test-Path $testDir) {
    $totals = [ordered]@{ tests = 0; failures = 0; errors = 0; skipped = 0 }
    Get-ChildItem $testDir -Filter 'TEST-*.xml' -File -ErrorAction SilentlyContinue | ForEach-Object {
        try {
            [xml]$xml = Get-Content $_.FullName -Raw
            $suite = $xml.testsuite
            if ($suite) {
                $totals.tests += [int]$suite.tests
                $totals.failures += [int]$suite.failures
                $totals.errors += [int]$suite.errors
                $totals.skipped += [int]$suite.skipped
            }
        } catch {
            Write-Warning "无法解析测试报告：$($_.FullName)"
        }
    }
    $results.unitTests = $totals
}

$libsDir = Join-Path $ProjectRoot 'build\libs'
if (Test-Path $libsDir) {
    $results.artifacts = @(Get-ChildItem $libsDir -File | ForEach-Object {
        [ordered]@{ name = $_.Name; length = $_.Length; lastWriteTime = $_.LastWriteTime.ToString('o') }
    })
}

$results.completedAt = (Get-Date).ToString('o')
$results | ConvertTo-Json -Depth 8 | Set-Content -Path $SummaryFile -Encoding UTF8

Write-Section '验证摘要'
Get-Content $SummaryFile
Write-Host "完整日志：$LogFile"
Write-Host "摘要文件：$SummaryFile"

$failedTasks = @($results.tasks | Where-Object { $_.exitCode -ne 0 })
if ($failedTasks.Count -gt 0) {
    exit 1
}
exit 0
