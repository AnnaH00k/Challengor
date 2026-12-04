# Store and website screenshots on a running Android emulator or device with the debug build installed.
# Windows PowerShell 5.1 port of capture-android.sh (keep both in step).
# Usage:  powershell -ExecutionPolicy Bypass -File store-screenshots\capture-android.ps1 [--no-seed]
# Options (environment variables): ONLY (routes, space separated), MODES ("free premium"), SETTLE (s, 8),
# LAUNCH_TIMEOUT (s, 90). Example:
#   $env:MODES = 'premium'; $env:ONLY = 'calendar done'; .\store-screenshots\capture-android.ps1 --no-seed
# See README.md.
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
Add-Type -AssemblyName System.Drawing

$PKG = 'tech.hookin.challengor'
$ACTIVITY = "$PKG/.MainActivity"
$NoSeed = $args -contains '--no-seed'

# adb from PATH, else from the Android SDK.
$adb = (Get-Command adb -ErrorAction SilentlyContinue | Select-Object -First 1).Source
if (-not $adb) {
    foreach ($sdk in @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, "$env:LOCALAPPDATA\Android\Sdk")) {
        if ($sdk -and (Test-Path "$sdk\platform-tools\adb.exe")) { $adb = "$sdk\platform-tools\adb.exe"; break }
    }
}
if (-not $adb) { throw 'adb not found. Add platform-tools to PATH or set ANDROID_HOME.' }

# Every screen: number, route and file name (see README.md).
$SCREENS = @(
    '01:today:01-today'
    '02:challenge:02-challenge-journey'
    '03:focus:03-focus-recording'
    '04:worklapse:04-work-timelapse'
    '05:streak:05-streak-freezes'
    '06:share:06-share-card'
    '07:moments:07-moments'
    '08:support:08-support-ad-free'
    '09:calendar:09-calendar'
    '10:tracker:10-tracker'
    '11:explore:11-explore'
    '12:create:12-create'
    '13:stats:13-stats'
    '14:done:14-done'
)
# Google Play takes at most 8 per set.
$PLAY_PREMIUM = @('01', '02', '03', '09', '10', '13', '12', '14')
$PLAY_FREE = @('01', '02', '03', '09', '10', '13', '14', '08')
# The website: every screen ad-free, and a few with ads.
$WEB_PREMIUM = @('01', '02', '03', '04', '05', '06', '07', '09', '10', '11', '12', '13', '14')
$WEB_FREE = @('01', '02', '08')

$LaunchTimeout = if ($env:LAUNCH_TIMEOUT) { [int]$env:LAUNCH_TIMEOUT } else { 90 }
$Settle = if ($env:SETTLE) { [int]$env:SETTLE } else { 8 }
$Only = if ($env:ONLY) { @($env:ONLY -split '\s+' | Where-Object { $_ }) } else { @() }
$Modes = if ($env:MODES) { @($env:MODES -split '\s+' | Where-Object { $_ }) } else { @('free', 'premium') }
$TmpShot = Join-Path $env:TEMP "challengor-shot-$PID.png"

# Runs adb and returns its output as text. Native stderr must not stop the script.
function Invoke-Adb {
    $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
    try { & $adb @args 2>$null } finally { $ErrorActionPreference = $old }
}

# Saves a screenshot to <file>. PowerShell's ">" would turn the PNG bytes into text, so the output
# goes straight to the file through Start-Process. Returns the file size in bytes.
function Save-Screencap([string]$file) {
    if (Test-Path -LiteralPath $file) { Remove-Item -LiteralPath $file -Force }
    $p = Start-Process -FilePath $adb -ArgumentList 'exec-out', 'screencap', '-p' -RedirectStandardOutput $file `
        -NoNewWindow -Wait -PassThru
    if ($p.ExitCode -ne 0 -or -not (Test-Path -LiteralPath $file)) { return 0 }
    return (Get-Item -LiteralPath $file).Length
}

function Get-ImageSize([string]$file) {
    $img = [System.Drawing.Image]::FromFile((Resolve-Path -LiteralPath $file).Path)
    try { return "$($img.Width)x$($img.Height)" } finally { $img.Dispose() }
}

# Starts the app with demo extras and waits until the demo is ready and the screen has settled.
# A busy emulator now and then kills the app while it starts ("failed to complete startup"), so each
# start gets $timeout seconds (90 by default; seeding more) and one retry. Returns $false if both time out.
function Start-Demo([string]$adFree, [string]$route, [int]$timeout = $LaunchTimeout, [string[]]$extra = @()) {
    foreach ($attempt in 1, 2) {
        Invoke-Adb logcat -c | Out-Null
        $am = @('shell', 'am', 'start', '-S', '-n', $ACTIVITY, '--ez', 'demo_ad_free', $adFree,
            '--es', 'demo_ads', 'placeholder', '--es', 'screenshot_route', $route) + $extra
        Invoke-Adb @am | Out-Null
        $deadline = (Get-Date).AddSeconds($timeout)
        while ((Get-Date) -le $deadline) {
            $log = (Invoke-Adb logcat -d -s System.out) -join "`n"
            if ($log -match 'ChallengorDemo: ready') { break }
            Start-Sleep -Seconds 2
        }
        # The plain loading screen compresses to a tiny PNG; wait until the app has drawn its screen.
        while ((Get-Date) -le $deadline) {
            if ((Save-Screencap $TmpShot) -gt 60000) { break }
            Start-Sleep -Seconds 2
        }
        if ((Get-Date) -le $deadline) { Start-Sleep -Seconds $Settle; return $true }
        Write-Warning "$route did not start within ${timeout}s (attempt $attempt)"
    }
    return $false
}

function Get-Screen([string]$nn) {
    foreach ($s in $SCREENS) {
        $p = $s -split ':'
        if ($p[0] -eq $nn) { return @{ Route = $p[1]; Name = $p[2] } }
    }
    throw "Unknown screen $nn"
}

# Takes screen <nn> into <file>. Returns $false when skipped.
function Save-Shot([string]$adFree, [string]$nn, [string]$file) {
    $screen = Get-Screen $nn
    if ($Only.Count -gt 0 -and $Only -notcontains $screen.Route) { return $false }
    if (-not (Start-Demo $adFree $screen.Route)) {
        Write-Warning "skipped $($screen.Name) ($adFree)"; return $false
    }
    if ((Save-Screencap $file) -le 0) { Write-Warning "screencap of $($screen.Name) failed"; return $false }
    Write-Host "$($screen.Name) ($adFree): $(Get-ImageSize $file)"
    return $true
}

function Send-DemoCommand([string[]]$commandArgs) {
    $a = @('shell', 'am', 'broadcast', '-a', 'com.android.systemui.demo', '-e', 'command') + $commandArgs
    Invoke-Adb @a | Out-Null
}

try {
    # 1080 x 2160 (2:1, within Google Play's limits), clean status bar.
    Invoke-Adb shell wm size 1080x2160 | Out-Null
    Invoke-Adb shell settings put global sysui_demo_allowed 1 | Out-Null
    Send-DemoCommand @('enter')
    Send-DemoCommand @('clock', '-e', 'hhmm', '0941')
    Send-DemoCommand @('battery', '-e', 'level', '100', '-e', 'plugged', 'false')
    Send-DemoCommand @('network', '-e', 'wifi', 'show', '-e', 'level', '4', '-e', 'fully', 'true')
    Send-DemoCommand @('network', '-e', 'mobile', 'hide')
    Send-DemoCommand @('notifications', '-e', 'visible', 'false')
    Invoke-Adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS | Out-Null
    # Focus mode hides the system bars; skip Android's one-time "Viewing full screen" hint.
    Invoke-Adb shell settings put secure immersive_mode_confirmations confirmed | Out-Null

    # Four fresh years of the demo user "Charlotte" (photos, collage video, work timelapse). Takes a few minutes on an emulator.
    # The seeder uses the stock photos and clip in demo-media\ (see its CREDITS.md) instead of drawn pictures.
    if (-not $NoSeed) {
        Invoke-Adb shell rm -rf /data/local/tmp/demo-media | Out-Null
        Invoke-Adb push (Join-Path $PSScriptRoot 'demo-media') /data/local/tmp/demo-media | Out-Null
        Invoke-Adb shell am force-stop $PKG | Out-Null
        Invoke-Adb shell "run-as $PKG sh -c 'rm -rf files/demo-media && cp -r /data/local/tmp/demo-media files/'" | Out-Null
        Invoke-Adb shell rm -rf /data/local/tmp/demo-media | Out-Null
        if (-not (Start-Demo 'false' 'today' 900 @('--ez', 'seed_demo', 'true'))) { throw 'Seeding the demo timed out.' }
    }

    # Each screen is taken once per mode, for the website and Google Play, and copied where else it goes.
    foreach ($mode in $Modes) {
        if ($mode -eq 'premium') { $adFree = 'true'; $web = $WEB_PREMIUM; $play = $PLAY_PREMIUM }
        else { $adFree = 'false'; $web = $WEB_FREE; $play = $PLAY_FREE }
        New-Item -ItemType Directory -Force "web\$mode", "android\$mode" | Out-Null
        if ($Only.Count -eq 0) { Remove-Item "web\$mode\*.png", "android\$mode\*.png" -ErrorAction SilentlyContinue }
        $order = @($web | Select-Object -Unique) + @($play | Where-Object { $web -notcontains $_ })
        foreach ($nn in $order) {
            $file = "$((Get-Screen $nn).Name).png"
            $shot = "$TmpShot.out.png"
            if (-not (Save-Shot $adFree $nn $shot)) { continue }
            if ($web -contains $nn) { Copy-Item -LiteralPath $shot "web\$mode\$file" -Force }
            if ($play -contains $nn) { Copy-Item -LiteralPath $shot "android\$mode\$file" -Force }
            Remove-Item -LiteralPath $shot -Force
        }
    }
}
finally {
    Send-DemoCommand @('exit')
    Invoke-Adb shell wm size reset | Out-Null
    Remove-Item -LiteralPath $TmpShot, "$TmpShot.out.png" -Force -ErrorAction SilentlyContinue
}
