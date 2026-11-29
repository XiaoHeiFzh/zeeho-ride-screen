param(
    [Parameter(Mandatory = $true)][string]$AndroidSdk,
    [string]$DebugKeystore = (Join-Path $env:USERPROFILE '.android/debug.keystore')
)

$ErrorActionPreference = 'Stop'
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$sourceApk = Join-Path $projectRoot 'app/build/outputs/apk/debug/app-debug.apk'
$outputDir = Join-Path $projectRoot 'dist'
$gradleSource = Get-Content -LiteralPath (Join-Path $projectRoot 'app/build.gradle.kts') -Raw -Encoding UTF8
$versionMatch = [regex]::Match($gradleSource, 'val appVersionName = "([0-9]+\.[0-9]+\.[0-9]+)"')
if (-not $versionMatch.Success) { throw '无法从 app/build.gradle.kts 读取版本号' }
$outputApk = Join-Path $outputDir ("zeeho-ride-screen-{0}-debug.apk" -f $versionMatch.Groups[1].Value)
$signer = Join-Path $AndroidSdk 'build-tools/34.0.0/apksigner.bat'

if (-not (Test-Path -LiteralPath $sourceApk)) { throw "请先运行 :app:assembleDebug：$sourceApk" }
if (-not (Test-Path -LiteralPath $DebugKeystore)) { throw "找不到本机 debug keystore：$DebugKeystore" }
if (-not (Test-Path -LiteralPath $signer)) { throw "找不到 apksigner：$signer" }

New-Item -ItemType Directory -Force -Path $outputDir | Out-Null
& $signer sign --ks $DebugKeystore --ks-key-alias androiddebugkey `
    --ks-pass pass:android --key-pass pass:android `
    --v1-signing-enabled true --v2-signing-enabled true `
    --out $outputApk $sourceApk
if ($LASTEXITCODE -ne 0) { throw "APK 签名失败（$LASTEXITCODE）" }
& $signer verify --min-sdk-version 21 $outputApk
if ($LASTEXITCODE -ne 0) { throw "APK 签名校验失败（$LASTEXITCODE）" }
Write-Output $outputApk
