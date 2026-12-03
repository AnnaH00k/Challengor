# Renders the store pictures of pictures.json with headless Chrome or Edge.
# Usage:  powershell -ExecutionPolicy Bypass -File store-screenshots\frames\render.ps1 [-Sizes android,ios,ipad] [-Ids today,time]
# Output: store-screenshots\store\<size>\<nn>-<id>.png (nn = position in pictures.json).
param(
    [string[]]$Sizes = @('android', 'ios', 'ipad'),
    [string[]]$Ids = @(),
    [string]$Browser = ''
)
$ErrorActionPreference = 'Stop'
# With -File, "a,b" arrives as one string.
$Sizes = @($Sizes | ForEach-Object { $_ -split ',' } | Where-Object { $_ })
$Ids = @($Ids | ForEach-Object { $_ -split ',' } | Where-Object { $_ })
Add-Type -AssemblyName System.Drawing

$frames = $PSScriptRoot
$outRoot = Join-Path (Split-Path $frames -Parent) 'store'

if (-not $Browser) {
    $candidates = @(
        "$env:ProgramFiles\Google\Chrome\Application\chrome.exe",
        "${env:ProgramFiles(x86)}\Google\Chrome\Application\chrome.exe",
        "$env:LOCALAPPDATA\Google\Chrome\Application\chrome.exe",
        "${env:ProgramFiles(x86)}\Microsoft\Edge\Application\msedge.exe",
        "$env:ProgramFiles\Microsoft\Edge\Application\msedge.exe"
    )
    $Browser = $candidates | Where-Object { $_ -and (Test-Path $_) } | Select-Object -First 1
}
if (-not $Browser) { throw 'Neither Chrome nor Edge found. Pass -Browser <path to chrome.exe>.' }
Write-Host "Browser: $Browser"

$data = Get-Content -Raw -Encoding UTF8 (Join-Path $frames 'pictures.json') | ConvertFrom-Json
# A separate profile, so a running browser window does not take over the job.
$profileDir = Join-Path $env:TEMP "challengor-frames-$PID"

try {
    foreach ($size in $Sizes) {
        $dim = $data.sizes.$size
        if (-not $dim) { throw "Unknown size $size" }
        $w = [int]$dim[0]; $h = [int]$dim[1]
        $outDir = Join-Path $outRoot $size
        New-Item -ItemType Directory -Force $outDir | Out-Null
        $n = 0
        foreach ($pic in $data.pictures) {
            $n++
            if ($Ids.Count -gt 0 -and $Ids -notcontains $pic.id) { continue }
            $out = Join-Path $outDir ('{0:D2}-{1}.png' -f $n, $pic.id)
            if (Test-Path $out) { Remove-Item $out -Force }
            $url = ([Uri](Join-Path $frames 'compose.html')).AbsoluteUri + "?id=$($pic.id)&size=$size"
            $chromeArgs = @(
                '--headless=new', '--disable-gpu', '--hide-scrollbars', '--mute-audio',
                '--no-first-run', '--no-default-browser-check', "--user-data-dir=`"$profileDir`"",
                '--allow-file-access-from-files', '--force-device-scale-factor=1',
                '--default-background-color=00000000', '--virtual-time-budget=5000',
                "--window-size=$w,$h", "--screenshot=`"$out`"", "`"$url`""
            )
            $p = Start-Process -FilePath $Browser -ArgumentList $chromeArgs -Wait -PassThru -NoNewWindow `
                -RedirectStandardError "$profileDir.log"
            if (-not (Test-Path $out)) { Write-Warning "$size/$($pic.id): no picture (exit $($p.ExitCode))"; continue }
            $img = [System.Drawing.Image]::FromFile($out)
            try { $got = "$($img.Width)x$($img.Height)" } finally { $img.Dispose() }
            $flag = if ($got -ne "${w}x${h}") { "  (expected ${w}x${h})" } else { '' }
            Write-Host ("{0,-7} {1}  {2}{3}" -f $size, (Split-Path $out -Leaf), $got, $flag)
        }
    }
}
finally {
    if ($env:FRAMES_DEBUG) { Get-Content "$profileDir.log" -Tail 20 }
    Remove-Item -Recurse -Force $profileDir, "$profileDir.log" -ErrorAction SilentlyContinue
}
