const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const assert = require('assert/strict');
const safetyStage = process.argv.includes('--safety');
const hash = bytes => crypto.createHash('sha256').update(bytes).digest('hex').toUpperCase();
const sha256 = file => hash(fs.readFileSync(file));
const files = [
  'car/api/src/main/java/com/dbtool/carplay/api/CarPlatform.kt',
  'car/api/src/main/java/com/dbtool/carplay/api/vehicle/CarVehicleStatusSource.kt',
  'car/app/src/main/AndroidManifest.xml',
  'car/core-bridge/src/main/java/com/dbtool/carplay/bridge/UpstreamVehicleStatusBridge.kt',
  'car/core-bridge/src/main/java/com/dbtool/carplay/bridge/CarPlaySessionBridge.kt',
  'car/core-bridge/src/test/java/com/dbtool/carplay/bridge/UpstreamVehicleStatusBridgeTest.kt',
  'car/core-bridge/src/test/java/com/dbtool/carplay/bridge/VehicleStatusWiringTest.kt',
  'car/platform-geely/src/main/java/com/dbtool/carplay/geely/GeelyCarPlatform.kt',
  'shared/src/main/java/com/shilapi/xcertplay/iap2/catalog/Iap2Endpoint.kt',
  'shared/src/main/java/com/shilapi/xcertplay/mfi/Iap2MfiAuthenticationClient.kt',
  'shared/src/main/java/com/shilapi/xcertplay/orchestration/CarPlayController.kt',
  'shared/src/main/java/com/shilapi/xcertplay/transport/Iap2IdentificationClient.kt',
  'shared/src/main/java/com/shilapi/xcertplay/transport/Iap2VehicleStatusClient.kt',
  'shared/src/main/java/com/shilapi/xcertplay/transport/Iap2WiredControlClient.kt',
  'shared/src/main/java/com/shilapi/xcertplay/transport/Iap2WirelessControlClient.kt',
  'shared/src/test/java/com/shilapi/xcertplay/transport/Iap2VehicleStatusClientTest.kt',
  'docs/OSN2-VEHICLE-API-REFERENCE-20261120.md',
];
if (safetyStage) files.push(
  'car/app/src/main/java/com/dbtool/carplay/app/CarPlayApplication.kt',
  'car/ui/src/main/java/com/dbtool/carplay/ui/screens/SettingsScreen.kt',
  'car/ui/src/main/java/com/dbtool/carplay/ui/screens/VehicleReadSafetySection.kt',
  'car/ui/src/test/java/com/dbtool/carplay/ui/screens/VehicleReadSafetySectionTest.kt',
  'verification/apple-product/vehicle-read-safety-switch-20261121.md',
  'verification/apple-product/vehicle-read-safety-test-summary-20261121.json',
  'verification/apple-product/summarize-vehicle-status-tests.cjs',
  'verification/apple-product/make-vehicle-status-source-manifest.cjs',
  'verification/apple-product/freeze-vehicle-read-safety-evidence.cjs',
);
for (const directory of [
  'car/platform-geely/src/main/java/com/dbtool/carplay/geely/vehicle',
  'car/platform-geely/src/test/java/com/dbtool/carplay/geely/vehicle',
  ...(safetyStage ? [
    'car/api/src/main/java/com/dbtool/carplay/api/vehicle',
    'car/api/src/test/java/com/dbtool/carplay/api/vehicle',
  ] : []),
]) {
  for (const file of fs.readdirSync(directory).filter(file => file.endsWith('.kt'))) {
    files.push(path.join(directory, file).replaceAll('\\', '/'));
  }
}
const version = fs.readFileSync('car/app/version.properties', 'utf8');
assert.match(version, /^versionName=1\.4\.2\r?$/m);
assert.match(version, /^versionCode=375\r?$/m);
const mergedManifest = fs.readFileSync(
  'car/app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml', 'utf8');
assert.match(mergedManifest, /package="io\.dushu\.car"/);
assert.match(mergedManifest, /android:versionCode="375"/);
assert.match(mergedManifest, /android:versionName="1\.4\.2"/);
assert.match(mergedManifest, /<uses-permission android:name="android\.car\.permission\.CAR_VENDOR_EXTENSION"/);
assert.match(mergedManifest, /<uses-library\s+android:name="android\.car"\s+android:required="false"/);
assert(!mergedManifest.includes('android:sharedUserId'));
assert(!mergedManifest.includes('REQUEST_INSTALL_PACKAGES'));
const prior = JSON.parse(fs.readFileSync(path.join(__dirname, 'phone-card-100-source-manifest.json'), 'utf8')
  .replace(/^\uFEFF/, ''));
function replaceOnce(text, from, to) {
  assert.equal(text.split(from).length, 2, `Expected exactly one bounded safety edit: ${from}`);
  return text.replace(from, to);
}
const unchangedLayout = prior.map(item => {
  const digest = sha256(item.path);
  const result = { path: item.path, sha256: digest, unchangedSince2244: digest === item.sha256 };
  if (!result.unchangedSince2244 && safetyStage && item.path.replaceAll('\\', '/').endsWith('/SettingsScreen.kt')) {
    let restored = fs.readFileSync(item.path, 'utf8').replaceAll('\r\n', '\n');
    restored = replaceOnce(restored,
      'CarSettingsSection.VEHICLE -> VehicleSection(draft, update, model, actions)',
      'CarSettingsSection.VEHICLE -> VehicleSection(draft, update, model)');
    restored = replaceOnce(restored,
      'private fun VehicleSection(\n    draft: CarSessionSettings,\n    update: (CarSessionSettings) -> Unit,\n    model: CarUiModel,\n    actions: CarUiActions,',
      'private fun VehicleSection(\n    draft: CarSessionSettings,\n    update: (CarSessionSettings) -> Unit,\n    model: CarUiModel,');
    restored = replaceOnce(restored,
      '    VehicleReadSafetySection(onReconnect = { actions.applySettings(draft, reconnect = true) })\n', '');
    const candidates = [restored, restored.replaceAll('\n', '\r\n')];
    assert(candidates.some(text => hash(text) === item.sha256), 'SettingsScreen has changes beyond the three authorized safety wiring edits');
    result.authorizedSafetyWiringOnly = true;
    result.restored2244Sha256 = item.sha256;
  }
  assert(result.unchangedSince2244 || result.authorizedSafetyWiringOnly, `Unrelated 2244 source changed: ${item.path}`);
  return result;
});
const rows = [...new Set(files)].sort().map(file => ({
  path: file, bytes: fs.statSync(file).size, sha256: sha256(file),
}));
const result = {
  scope: safetyStage ?
    'Read-only Vehicle Status plus default-off safety switch; no APK generated or installed.' :
    'Read-only Vehicle Status integration and API reference; no APK generated or installed.',
  versionName: '1.4.2', versionCode: 375,
  files: rows,
  unchanged2244Layout: unchangedLayout,
  mergedManifest: {
    path: 'car/app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml',
    sha256: sha256('car/app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml'),
    permissionDeclaredNotGranted: true,
    optionalCarLibrary: true,
  },
};
const output = safetyStage ? 'vehicle-read-safety-source-manifest-20261121.json' : 'vehicle-status-source-manifest-20261120.json';
fs.writeFileSync(path.join(__dirname, output), JSON.stringify(result, null, 2));
console.log(JSON.stringify({files: rows.length, unchanged2244Layout: unchangedLayout, apiReference: rows.find(row => row.path.includes('API-REFERENCE'))}, null, 2));
