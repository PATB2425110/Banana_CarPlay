$ErrorActionPreference='Stop'
$root=Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
$bridge='C:\Users\17900\dbplay-build\Jiaozi-HudBridge-NavRecovery-20261120'
$out='C:\Users\17900\Desktop\饺子互联\Apple CarPlay'
$source=Join-Path $bridge 'release\Jiaozi-HudBridge-0.13-13-nav-recovery-release.apk'
$car=Get-Content (Join-Path $out '交付清单.json') -Raw -Encoding UTF8|ConvertFrom-Json
if($car.sourceProject -ne $root -or $car.versionCode -ne 375){throw 'Run CarPlay verifier first'}
$rows=Get-Content (Join-Path $PSScriptRoot 'test-summary.json') -Raw -Encoding UTF8|ConvertFrom-Json
foreach($r in $rows){if($r.failures -ne 0 -or $r.errors -ne 0 -or $r.skipped -ne 0){throw 'CarPlay tests not clean'}}
$hostLog='C:\Users\17900\AppData\Local\Temp\opencode\jiaozi013-host-tests-final.log'
$passes=@(Get-Content $hostLog|Select-String '^PASS:')
if($passes.Count -ne 10){throw 'Bridge full host test results missing'}
$java='C:\Program Files\Android\Android Studio\jbr\bin\java.exe'
$bt='C:\Users\17900\AppData\Local\Android\Sdk\build-tools\34.0.0'
$sig=& $java -jar "$bt\lib\apksigner.jar" verify --verbose --print-certs $source
if($LASTEXITCODE -ne 0){throw 'Bridge signature verification failed'}
$cert='f2cedbed94d0090d5ffc4d1686886a0bc0aeed9748942be4c93f9f6a2dc98862'
if(-not (($sig -join "`n").Contains($cert))){throw 'Wrong bridge identity'}
& "$bt\zipalign.exe" -c 4 $source
if($LASTEXITCODE -ne 0){throw 'Bridge alignment failed'}
$stamp=Get-Date -Format yyyyMMddHHmmss
$name="Jiaozi-HudBridge-0.13-13-$stamp.apk"
$target=Join-Path $out $name
if(Test-Path $target){throw 'Refuse to overwrite bridge delivery'}
$proof=Join-Path $out "双端导航恢复-$stamp"
New-Item $proof -ItemType Directory|Out-Null
Copy-Item $source $target
$sig|Out-File (Join-Path $proof 'bridge-signature.txt') -Encoding utf8
Copy-Item $hostLog (Join-Path $proof 'bridge-host-tests.log')
Copy-Item 'C:\Users\17900\AppData\Local\Temp\opencode\jiaozi013-build.log' (Join-Path $proof 'bridge-build.log')
foreach($name in @('dex-audit-final.txt','recovery-scope-final.txt','protocol-final.txt')){
    Copy-Item (Join-Path $bridge "build\$name") $proof
}
foreach($name in @('joint-navigation-recovery-20261120.md','joint-navigation-manual-checklist-20261120.md','test-summary.json','full-tests.log','release-build.log')){
    Copy-Item (Join-Path $PSScriptRoot $name) $proof
}
Add-Type -AssemblyName System.IO.Compression.FileSystem
Add-Type -AssemblyName System.IO.Compression
$archive=Join-Path $proof 'Jiaozi-HudBridge-0.13-source.zip'
$zip=[IO.Compression.ZipFile]::Open($archive,[IO.Compression.ZipArchiveMode]::Create)
try {
    foreach($file in Get-ChildItem $bridge -Recurse -File){
        $rel=$file.FullName.Substring($bridge.Length+1)
        if($rel -match '^(build|release)\\'){continue}
        [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip,$file.FullName,$rel.Replace('\','/'),[IO.Compression.CompressionLevel]::Optimal)|Out-Null
    }
}finally{$zip.Dispose()}
$record=[ordered]@{
    carplay=$car.file;carplaySHA256=$car.sha256
    bridge=[IO.Path]::GetFileName($target);bridgeSHA256=(Get-FileHash $target).Hash
    bridgeVersion='0.13';bridgeCode=13;bridgeCertificateSHA256=$cert
    sourceArchiveSHA256=(Get-FileHash $archive).Hash
    carplayTests=($rows|Measure-Object tests -Sum).Sum
    bridgeHostAssertions=679;bridgeScopeChecks=56
    sourceBridge=$bridge;installed=$false;vehicleAccepted=$false;shieldProtected=$false
}
$record|ConvertTo-Json -Depth 5|Out-File (Join-Path $proof '双端交付清单.json') -Encoding utf8
Write-Output "PASS: bridge delivered: $target"
Write-Output "SHA256: $($record.bridgeSHA256)"
Write-Output "Pair evidence and source: $proof"
