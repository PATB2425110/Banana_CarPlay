$ErrorActionPreference='Stop'
$root=Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
$metadataPath=Join-Path $root 'car\app\build\outputs\apk\release\output-metadata.json'
$metadata=Get-Content $metadataPath -Raw -Encoding UTF8|ConvertFrom-Json
$item=$metadata.elements[0]
if($metadata.applicationId -ne 'io.dushu.car' -or $item.versionName -ne '1.4.2' -or $item.versionCode -ne 375){throw 'Wrong replacement identity/version'}
$apk=Join-Path (Split-Path $metadataPath) $item.outputFile
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr';$env:PATH="$env:JAVA_HOME\bin;$env:PATH"
$bt='C:\Users\17900\AppData\Local\Android\Sdk\build-tools\37.0.0'
$sig=& "$bt\apksigner.bat" verify --verbose --print-certs --min-sdk-version 28 $apk
if($LASTEXITCODE -ne 0){throw 'APK signature failed'}
$cert='30ded7ab47342f2b3a4746f42c37544cdd6ed181d1e257c37d3c3cc93756a97e'
if(-not (($sig -join "`n").Contains($cert))){throw 'Not original DBPLAY certificate'}
$sig|Out-File (Join-Path $PSScriptRoot 'signature.txt') -Encoding utf8
& "$bt\zipalign.exe" -c -p 4 $apk;if($LASTEXITCODE -ne 0){throw 'APK alignment failed'}
$badging=& "$bt\aapt.exe" dump badging $apk;if($LASTEXITCODE -ne 0){throw 'Badging failed'}
if(-not (($badging -join "`n").Contains("application-label:'Apple CarPlay'"))){throw 'Wrong application label'}
$badging|Out-File (Join-Path $PSScriptRoot 'badging.txt') -Encoding utf8
$manifest=& "$bt\aapt.exe" dump xmltree $apk AndroidManifest.xml;if($LASTEXITCODE -ne 0){throw 'Manifest failed'}
if(($manifest -join "`n").Contains('android.permission.REQUEST_INSTALL_PACKAGES')){throw 'Install permission remains'}
$manifest|Out-File (Join-Path $PSScriptRoot 'manifest.txt') -Encoding utf8
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip=[IO.Compression.ZipFile]::OpenRead($apk);$dex=''
try{
 foreach($e in $zip.Entries){
  if($e.FullName -match 'libdbplayadb|libdbplaybusybox|assets/sponsor/|assets/cluster-themes/'){throw ('Removed binary/resource remains: '+$e.FullName)}
  if($e.FullName -match '^classes\d*\.dex$'){$reader=New-Object IO.StreamReader($e.Open(),[Text.Encoding]::UTF8);try{$dex+=$reader.ReadToEnd()}finally{$reader.Dispose()}}
 }
 foreach($marker in @('Lynk&Co','immersive_navigation_enabled','immersive_navigation_card','window_multi_touch pointers=','com.stewie.carplay.hudbridge.ICarPlayHudBridge','DBPLAY_LYNK_BRIDGE_V1','DBPLAY_LYNK_LANES_V1','localApplied=')){
  if(-not $dex.Contains($marker)){throw ('Required implementation missing: '+$marker)}
 }
 if($dex.Contains('赞助 DBPlay') -or $dex.Contains('has_seen_sponsor_prompt_v1')){throw 'Startup sponsor prompt remains in APK'}
 if($dex.Contains('DBPlay-HUD-OVERLAY-PROBE') -or $dex.Contains('HudOverlayProbe')){throw 'Legacy HUD overlay probe remains in APK'}
  foreach($marker in @('immersive_glass_color','immersive_glass_transparency','三卡片颜色与透明度')){
   if(-not $dex.Contains($marker)){throw ('Missing glass appearance controls: '+$marker)}
 }
 foreach($marker in @('投屏仪表','沉浸式导航（与仪表投屏互斥）')){if(-not $dex.Contains($marker)){throw ('Missing separate settings category: '+$marker)}}
 foreach($removed in @('高级通道映射','试听当前媒体通道','试听当前导航通道','导航卡横向位置：','导航卡纵向位置：','显示主页导航卡片','允许无导航时手动开启')){
  if($dex.Contains($removed)){throw ('Removed reachable UI text still packaged: '+$removed)}
 }
 foreach($marker in @('仪表显示苹果原生导航信息卡片','应用沉浸安全区数值','沉浸导航显示苹果原生卡片','沉浸导航内容对齐','恢复沉浸窗口默认安全区','使用车机麦克风','使用方向盘按键控制媒体','使用无损传输','higher_quality_media','当前音频流规格','未协商／当前无活动流')){
  if(-not $dex.Contains($marker)){throw ('Missing requested UI update: '+$marker)}
 }
}finally{$zip.Dispose()}
$baseline=Get-Content (Join-Path $root 'verification\immersive\original-source-manifest.json') -Raw -Encoding UTF8|ConvertFrom-Json
foreach($r in $baseline){if((Get-FileHash (Join-Path 'C:\Users\17900\dbplay-build\DBPlay-dev' $r.path)).Hash -ne $r.sha256){throw ('Old project changed: '+$r.path)}}
$out='C:\Users\17900\Desktop\饺子互联\Apple CarPlay';New-Item $out -ItemType Directory -Force|Out-Null
$priorRecord=Join-Path $out '交付清单.json'
if(Test-Path $priorRecord){
 $prior=Get-Content $priorRecord -Raw -Encoding UTF8|ConvertFrom-Json
 $archive=Join-Path $out (([IO.Path]::GetFileNameWithoutExtension($prior.file))+'-交付清单.json')
 if(!(Test-Path $archive)){Copy-Item $priorRecord $archive}
}
$target=Join-Path $out $item.outputFile;if(Test-Path $target){throw 'Refuse overwrite delivery APK'}
Copy-Item $apk $target
$hash=(Get-FileHash $apk -Algorithm SHA256).Hash
$testRows=Get-Content (Join-Path $PSScriptRoot 'test-summary.json') -Raw -Encoding UTF8|ConvertFrom-Json
$testCount=($testRows|Measure-Object tests -Sum).Sum
if(-not ([IO.File]::ReadAllText((Join-Path $root 'car\api\src\main\java\com\dbtool\carplay\api\settings\AppleCarPlayProduct.kt')).Contains('hotspotMode = CarHotspotMode.GEELY_ROUTED'))){throw 'Wrong product hotspot policy'}
$record=[ordered]@{file=$item.outputFile;package='io.dushu.car';name='Apple CarPlay';versionName='1.4.2';versionCode=375;sha256=$hash;certificateSHA256=$cert;signatureSDK28=$true;zipalign=$true;adbAndBusyboxBinariesAbsent=$true;sponsorAndThemeAssetsAbsent=$true;startupSponsorAbsent=$true;separateImmersiveSettingsPresent=$true;installPermissionAbsent=$true;requiredImplementationMarkers=$true;oldSourceFilesUnchanged=$baseline.Count;tests=$testCount;vehicleInstalled=$false;vehicleAcceptance=$false;shieldProtected=$false;sourceProject=$root}
$record|ConvertTo-Json -Depth 5|Out-File (Join-Path $out '交付清单.json') -Encoding utf8
($hash+'  '+$item.outputFile)|Out-File (Join-Path $out 'SHA256SUMS.txt') -Encoding utf8
$proof=Join-Path $out ('验证记录\'+[IO.Path]::GetFileNameWithoutExtension($item.outputFile));New-Item $proof -ItemType Directory -Force|Out-Null
foreach($f in @('signature.txt','badging.txt','manifest.txt','test-summary.json','full-tests.log')){Copy-Item (Join-Path $PSScriptRoot $f) $proof -Force}
Copy-Item (Join-Path $PSScriptRoot 'release-build.log') (Join-Path $proof 'release-build.log') -Force
Copy-Item $metadataPath $proof -Force
Copy-Item (Join-Path $root 'docs\APPLE-CARPLAY-PRODUCT-20261116.md') (Join-Path $out ([IO.Path]::GetFileNameWithoutExtension($item.outputFile)+'-修改说明.md'))
Write-Output "PASS: signed replacement delivered: $target"
Write-Output "SHA256: $hash"
