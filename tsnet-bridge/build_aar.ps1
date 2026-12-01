$ErrorActionPreference = "Stop"

$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$projectRoot = Split-Path -Parent $scriptDir
$outputDir = Join-Path $projectRoot "app\libs"
$outputAar = Join-Path $outputDir "tsnet-bridge.aar"

$goPath = if ($env:GOPATH) { $env:GOPATH } else { Join-Path $env:USERPROFILE "go" }
$extraPaths = @("$goPath\bin")
if (Test-Path "C:\tools\go\bin") {
    $extraPaths = @("C:\tools\go\bin") + $extraPaths
}
$env:PATH = ($extraPaths -join ";") + ";" + $env:PATH

$env:ANDROID_HOME = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { Join-Path $env:LOCALAPPDATA "Android\Sdk" }
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$ndkBase = Join-Path $env:ANDROID_HOME "ndk"
if (-not $env:ANDROID_NDK_HOME -and (Test-Path $ndkBase)) {
    $latestNdk = Get-ChildItem $ndkBase | Sort-Object Name -Descending | Select-Object -First 1
    if ($latestNdk) {
        $env:ANDROID_NDK_HOME = $latestNdk.FullName
    }
}

if (-not (Test-Path $outputDir)) {
    New-Item -ItemType Directory -Force -Path $outputDir | Out-Null
}

# Map tsnet-bridge to a temporary virtual drive letter so gomobile's generated go.mod
# replace directive never embeds a personal local filesystem path inside libgojni.so.
$substDrive = $null
foreach ($letter in @('Z', 'Y', 'X', 'W', 'V', 'U', 'T')) {
    $candidate = "${letter}:"
    if (-not (Test-Path "$candidate\")) {
        & subst $candidate "$scriptDir" 2>$null
        if ($LASTEXITCODE -eq 0 -and (Test-Path "$candidate\go.mod")) {
            $substDrive = $candidate
            break
        }
    }
}

$buildWorkDir = if ($substDrive) { "$substDrive\" } else { $scriptDir }

Push-Location $buildWorkDir
try {
    Write-Output "Building $outputAar using Go $(& go version) and NDK $env:ANDROID_NDK_HOME ..."
    & gomobile bind -v `
        -trimpath `
        -target="android/arm64,android/amd64" `
        -androidapi=26 `
        -tags="ts_omit_logtail" `
        -ldflags="-s -w -buildid=" `
        -o "$outputAar" `
        .
    Write-Output "Built AAR: $outputAar"
    Get-Item $outputAar | Select-Object FullName, Length, LastWriteTime
} finally {
    Pop-Location
    if ($substDrive) {
        & subst $substDrive /D 2>$null
    }
}
