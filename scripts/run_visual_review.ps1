<#
.SYNOPSIS
End-to-end Glueck visual verification pipeline:
build -> unit/lint -> install APKs -> lock emulator env -> run DesignCaptureTest
-> binary-safe PNG pull -> Figma overlay/diff & optional baseline regression.
Compatible with Windows PowerShell 5.1 and PowerShell 7+.
#>
[CmdletBinding()]
param(
    [string]$Serial = "",
    [string[]]$Screens = @("S01", "S04", "S07", "S12", "S13"),
    [string[]]$Themes = @("light", "dark"),
    [switch]$SkipBuild,
    [string]$BaselineDir = ""
)

$ErrorActionPreference = "Stop"
$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
Push-Location $RepoRoot

function Resolve-AdbPath {
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $sdkAdb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
    if (Test-Path $sdkAdb) { return $sdkAdb }
    throw "adb.exe not found on PATH or at $sdkAdb"
}

function Invoke-Adb {
    param([string[]]$AdbArgs)
    $allArgs = @("-s", $script:ResolvedSerial) + $AdbArgs
    & $script:AdbPath @allArgs
    if ($LASTEXITCODE -ne 0) {
        throw "adb $($allArgs -join ' ') failed with exit code $LASTEXITCODE"
    }
}

function Pull-RemoteBinaryFile {
    param(
        [string]$RemoteCommand,
        [string]$LocalPath
    )
    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName = $script:AdbPath
    $psi.Arguments = "-s $($script:ResolvedSerial) exec-out $RemoteCommand"
    $psi.UseShellExecute = $false
    $psi.RedirectStandardOutput = $true
    $psi.RedirectStandardError = $true
    $psi.CreateNoWindow = $true

    $proc = [System.Diagnostics.Process]::Start($psi)
    $fs = [System.IO.File]::OpenWrite($LocalPath)
    try {
        $proc.StandardOutput.BaseStream.CopyTo($fs)
    } finally {
        $fs.Dispose()
    }
    $stderr = $proc.StandardError.ReadToEnd()
    $proc.WaitForExit()
    if ($proc.ExitCode -ne 0) {
        throw "Failed pulling $RemoteCommand ($($proc.ExitCode)): $stderr"
    }
}

try {
    $script:AdbPath = Resolve-AdbPath
    $devicesRaw = & $script:AdbPath devices
    $onlineSerials = @()
    foreach ($line in $devicesRaw) {
        if ($line -match "^([^\s]+)\s+device$") {
            $onlineSerials += $Matches[1]
        }
    }

    if ([string]::IsNullOrWhiteSpace($Serial)) {
        if ($onlineSerials.Count -eq 1) {
            $script:ResolvedSerial = $onlineSerials[0]
        } elseif ($onlineSerials.Count -eq 0) {
            throw "No online Android device/emulator found. Start Pixel_7_Pro or pass -Serial."
        } else {
            throw "Multiple devices connected ($($onlineSerials -join ', ')). Pass -Serial <serial>."
        }
    } else {
        if ($onlineSerials -notcontains $Serial) {
            throw "Device '$Serial' is not online. Connected: $($onlineSerials -join ', ')"
        }
        $script:ResolvedSerial = $Serial
    }

    Write-Host "==> Target device serial: $($script:ResolvedSerial)"
    $sdk = (& $script:AdbPath -s $script:ResolvedSerial shell getprop ro.build.version.sdk).Trim()
    $fingerprint = (& $script:AdbPath -s $script:ResolvedSerial shell getprop ro.build.fingerprint).Trim()
    $abi = (& $script:AdbPath -s $script:ResolvedSerial shell getprop ro.product.cpu.abi).Trim()
    $wmSize = (& $script:AdbPath -s $script:ResolvedSerial shell wm size).Trim()
    $wmDensity = (& $script:AdbPath -s $script:ResolvedSerial shell wm density).Trim()

    if (-not $SkipBuild) {
        Write-Host "==> Running Gradle unit tests, lint, and APK builds..."
        & (Join-Path $RepoRoot "gradlew.bat") ":app:testDebugUnitTest" ":app:lintDebug" ":app:assembleDebug" ":app:assembleDebugAndroidTest"
        if ($LASTEXITCODE -ne 0) {
            throw "Gradle build/test failed with exit code $LASTEXITCODE"
        }
    }

    $debugApk = Join-Path $RepoRoot "app\build\outputs\apk\debug\app-debug.apk"
    $testApk = Join-Path $RepoRoot "app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk"
    Write-Host "==> Installing Debug & AndroidTest APKs on $($script:ResolvedSerial)..."
    Invoke-Adb @("install", "-r", "-t", $debugApk)
    Invoke-Adb @("install", "-r", "-t", $testApk)

    Write-Host "==> Locking standard viewport / font_scale=1.0 / locale=vi-VN..."
    Invoke-Adb @("shell", "settings", "put", "system", "font_scale", "1.0")
    Invoke-Adb @("shell", "cmd", "locale", "set-app-locales", "com.glueck.app", "--locales", "vi-VN")
    & $script:AdbPath -s $script:ResolvedSerial shell "run-as com.glueck.app rm -rf files/review89 && run-as com.glueck.app mkdir -p files/review89" | Out-Null

    $normalizedScreens = @()
    foreach ($s in $Screens) {
        foreach ($part in ($s -split ",")) {
            $trimmed = $part.Trim()
            if ($trimmed) { $normalizedScreens += $trimmed }
        }
    }
    $normalizedThemes = @()
    foreach ($t in $Themes) {
        foreach ($part in ($t -split ",")) {
            $trimmed = $part.Trim().ToLowerInvariant()
            if ($trimmed) { $normalizedThemes += $trimmed }
        }
    }

    $testMap = @{
        "S01:light"       = @("s01LightNormal")
        "S01:dark"        = @("s01DarkNormal")
        "S04:light"       = @("s04LightNormal", "s04LightEasy")
        "S04:dark"        = @("s04DarkNormal", "s04DarkEasy")
        "S07:light"       = @("s07LightNormal", "s07LightEasy", "s07KeyboardAndSaveLight", "s07KeyboardAndSaveEasy")
        "S07:dark"        = @("s07DarkNormal", "s07DarkEasy")
        "S07_empty:light" = @("s07MissingAvatarLight")
        "S07_empty:dark"  = @("s07MissingAvatarDark")
        "S12:light"       = @("s12LightNormal")
        "S12:dark"        = @("s12DarkNormal")
        "S13:light"       = @("s13LightNormal", "s13LightEasy")
        "S13:dark"        = @("s13DarkNormal", "s13DarkEasy")
    }

    $isFullSuite = (($normalizedScreens -contains "S01") -and ($normalizedScreens -contains "S04") -and ($normalizedScreens -contains "S07") -and ($normalizedScreens -contains "S12") -and ($normalizedScreens -contains "S13") -and ($normalizedThemes -contains "light") -and ($normalizedThemes -contains "dark"))
    $classFilter = "com.glueck.app.review.DesignCaptureTest"
    if (-not $isFullSuite) {
        $methods = @()
        foreach ($scr in $normalizedScreens) {
            foreach ($thm in $normalizedThemes) {
                $key = "${scr}:${thm}"
                if ($testMap.ContainsKey($key)) {
                    foreach ($m in $testMap[$key]) {
                        $methods += "com.glueck.app.review.DesignCaptureTest#$m"
                    }
                }
            }
        }
        if ($methods.Count -gt 0) {
            $classFilter = $methods -join ","
        }
    }

    Write-Host "==> Running instrumentation ($classFilter)..."
    $instOut = & $script:AdbPath -s $script:ResolvedSerial shell am instrument -w -e class $classFilter com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
    $instText = ($instOut | Out-String)
    Write-Host $instText
    if ($LASTEXITCODE -ne 0 -or ($instText -notmatch "OK \(")) {
        throw "DesignCaptureTest instrumentation failed!"
    }

    $androidOutDir = Join-Path $RepoRoot "build\review89\android"
    $diffOutDir = Join-Path $RepoRoot "build\review89\diff"
    New-Item -ItemType Directory -Force -Path $androidOutDir | Out-Null
    New-Item -ItemType Directory -Force -Path $diffOutDir | Out-Null

    $fontScaleActual = (& $script:AdbPath -s $script:ResolvedSerial shell settings get system font_scale).Trim()
    $localeActual = (& $script:AdbPath -s $script:ResolvedSerial shell cmd locale get-app-locales com.glueck.app).Trim()
    @(
        "serial=$script:ResolvedSerial",
        "sdk=$sdk",
        "abi=$abi",
        "fingerprint=$fingerprint",
        "size=$wmSize",
        "density=$wmDensity",
        "font_scale=$fontScaleActual",
        "app_locale=$localeActual"
    ) | Set-Content -Path (Join-Path $RepoRoot "build\review89\device_env.txt") -Encoding UTF8

    Write-Host "==> Pulling rendered PNGs safely..."
    $remoteFiles = & $script:AdbPath -s $script:ResolvedSerial shell "run-as com.glueck.app ls files/review89"
    $pulledCount = 0
    foreach ($entry in $remoteFiles) {
        $fname = $entry.Trim()
        if ($fname -and $fname.EndsWith(".png")) {
            $dest = Join-Path $androidOutDir $fname
            Pull-RemoteBinaryFile -RemoteCommand "run-as com.glueck.app cat files/review89/$fname" -LocalPath $dest
            $pulledCount++
        }
    }
    Write-Host "==> Pulled $pulledCount PNGs to $androidOutDir"

    Write-Host "==> Generating overlay & diff report..."
    $pyArgs = @(
        (Join-Path $RepoRoot "scripts\visual_review.py"),
        "--screens", ($normalizedScreens -join ","),
        "--themes", ($normalizedThemes -join ","),
        "--android-dir", $androidOutDir,
        "--figma-dir", (Join-Path $RepoRoot "docs\assets\figma"),
        "--out-dir", $diffOutDir
    )
    if (-not [string]::IsNullOrWhiteSpace($BaselineDir)) {
        $pyArgs += @("--baseline-dir", $BaselineDir)
    }
    & python @pyArgs
    if ($LASTEXITCODE -ne 0) {
        throw "scripts/visual_review.py failed with exit code $LASTEXITCODE"
    }
} finally {
    Pop-Location
}
