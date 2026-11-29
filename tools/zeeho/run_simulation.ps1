$ErrorActionPreference = 'Stop'
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$buildDir = Join-Path $projectRoot '.build/zeeho-test'
New-Item -ItemType Directory -Force -Path $buildDir | Out-Null
$javaSources = @(Get-ChildItem -LiteralPath (Join-Path $projectRoot 'app/src/main/java/io/github/shaonialife/carptocar/zeeho') -Filter '*.java' |
    Where-Object Name -NE 'ZeehoPreviewSession.java' | ForEach-Object FullName) +
    @(Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.java' | ForEach-Object FullName)
& javac -encoding UTF-8 -d $buildDir $javaSources
if ($LASTEXITCODE -ne 0) { throw "模拟器源码编译失败（$LASTEXITCODE）" }
foreach ($name in @('ProtocolTest','PolicyTest','FrameGateTest','GestureTest','SessionTest',
                   'SessionFailureTest','SessionCancelTest','SourceEvidenceTest','SourceHistoryTest',
                   'DashboardProfileTest','SecretEnvelopeTest','PowerRetryTest',
                   'SubscriptionSlotTest','DiagnosticAssetTest','P2pPairingPolicyTest')) {
    & java -cp $buildDir $name
    if ($LASTEXITCODE -ne 0) { throw "$name 失败（$LASTEXITCODE）" }
}
