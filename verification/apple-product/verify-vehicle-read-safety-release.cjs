// Local signed-APK verification and non-overwriting delivery. No installation or vehicle access.
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const zlib = require('zlib');
const assert = require('assert/strict');
const { execFileSync } = require('child_process');
const root = path.resolve(__dirname, '../..');
process.chdir(root);
const temp = 'C:/Users/17900/AppData/Local/Temp/opencode';
const stateFile = path.join(__dirname, 'vehicle-read-safety-release-inputs-20261121.json');
const json = file => JSON.parse(fs.readFileSync(file, 'utf8').replace(/^\uFEFF/, ''));
const sha = file => crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex').toUpperCase();
const writeJson = (file, value) => fs.writeFileSync(file, JSON.stringify(value, null, 2), { flag: 'wx' });
const deliveryDirectory = path.dirname(json(path.join(__dirname, 'vehicle-api-document-delivery-20261121.json')).destination);
const originalRoot = 'C:/Users/17900/dbplay-build/DBPlay-dev';
function checkOriginal() {
  const rows = json('verification/immersive/original-source-manifest.json');
  for (const row of rows) assert.equal(sha(path.join(originalRoot, row.path)), row.sha256, `Original changed: ${row.path}`);
  return rows.length;
}
function buildInputs(directory, rows = []) {
  for (const entry of fs.readdirSync(directory, { withFileTypes: true })) {
    if (['build', '.gradle', '.git', '.kotlin', 'keystore'].includes(entry.name)) continue;
    const file = path.join(directory, entry.name);
    if (entry.isDirectory()) buildInputs(file, rows);
    else if (entry.isFile() && /\.(kt|kts|java|xml|pro|properties|toml)$/.test(file)) {
      rows.push({ path: file.replaceAll('\\', '/'), sha256: sha(file) });
    }
  }
  return rows;
}
function collectTests() {
  const totals = { tests: 0, failures: 0, errors: 0, skipped: 0 };
  const modules = [], files = [];
  for (const module of ['shared', 'car/api', 'car/core-bridge', 'car/platform-android',
    'car/platform-ecarx', 'car/platform-geely', 'car/ui', 'car/app']) {
    const directory = path.join(module, 'build/test-results/testDebugUnitTest');
    const row = { module, suites: 0, tests: 0, failures: 0, errors: 0, skipped: 0 };
    for (const name of fs.readdirSync(directory).filter(name => /^TEST-.*\.xml$/.test(name))) {
      const file = path.join(directory, name);
      const header = fs.readFileSync(file, 'utf8').match(/<testsuite\b[^>]*>/)?.[0];
      assert(header, `Missing suite: ${file}`);
      const attrs = Object.fromEntries([...header.matchAll(/(\w+)="([^"]*)"/g)].map(match => [match[1], match[2]]));
      for (const key of Object.keys(totals)) {
        assert(/^\d+$/.test(attrs[key]));
        row[key] += Number(attrs[key]);
        totals[key] += Number(attrs[key]);
      }
      row.suites++;
      files.push({ source: file, destination: path.join('junit', module, name), sha256: sha(file) });
    }
    assert(row.suites > 0, `No suites for ${module}`);
    modules.push(row);
  }
  assert.equal(totals.failures + totals.errors + totals.skipped, 0);
  return { modules, totals, files, scope: 'Eight-module local JVM tests, not vehicle/iPhone acceptance.' };
}
function logText(file) {
  const bytes = fs.readFileSync(file);
  return bytes.subarray(0, 2).equals(Buffer.from([0xFF, 0xFE])) ? bytes.toString('utf16le') : bytes.toString('utf8');
}
const mode = process.argv[2];
if (mode === 'preflight') {
  const tests = collectTests();
  const testLog = path.join(temp, 'vehicle-read-safety-release-tests-20261121.log');
  assert.match(logText(testLog), /BUILD SUCCESSFUL/);
  assert.match(logText(testLog), /182 actionable tasks: 182 executed/);
  const inputs = [...buildInputs('car'), ...buildInputs('shared/src')];
  for (const file of ['build.gradle.kts', 'settings.gradle.kts', 'gradle.properties', 'gradle/libs.versions.toml']) {
    inputs.push({ path: file, sha256: sha(file) });
  }
  const history = fs.readdirSync(deliveryDirectory, { withFileTypes: true })
    .filter(entry => entry.isFile())
    .map(entry => ({ path: entry.name, sha256: sha(path.join(deliveryDirectory, entry.name)) }));
  const state = { startedAtMs: Date.now(), inputs, history, tests, testLog,
    originalFilesUnchanged: checkOriginal(), deliveryDirectory };
  writeJson(stateFile, state);
  console.log(JSON.stringify({ scope: 'Release preflight', inputs: inputs.length,
    history: history.length, originalFilesUnchanged: state.originalFilesUnchanged, tests: tests.totals }, null, 2));
} else if (mode === 'deliver') {
  const state = json(stateFile);
  for (const row of state.inputs) assert.equal(sha(row.path), row.sha256, `Build input changed: ${row.path}`);
  for (const row of state.history) assert.equal(sha(path.join(deliveryDirectory, row.path)), row.sha256, `History changed: ${row.path}`);
  assert.equal(checkOriginal(), state.originalFilesUnchanged);
  for (const row of state.tests.files) assert.equal(sha(row.source), row.sha256, `JUnit evidence changed: ${row.source}`);
  const releaseLog = path.join(temp, 'vehicle-read-safety-release-build-20261121.log');
  assert.match(logText(releaseLog), /BUILD SUCCESSFUL/);
  assert(!logText(releaseLog).includes('BUILD FAILED'));
  const metadataFile = 'car/app/build/outputs/apk/release/output-metadata.json';
  assert(fs.statSync(metadataFile).mtimeMs >= state.startedAtMs, 'Stale release metadata');
  const metadata = json(metadataFile);
  assert.equal(metadata.applicationId, 'io.dushu.car');
  assert.equal(metadata.variantName, 'release');
  assert.equal(metadata.elements.length, 1);
  const item = metadata.elements[0];
  assert.equal(item.versionName, '1.4.2');
  assert.equal(item.versionCode, 375);
  assert.match(item.outputFile, /^AppleCarPlay-1\.4\.2-375-\d{12}\.apk$/);
  const apk = path.resolve(path.dirname(metadataFile), item.outputFile);
  assert(fs.statSync(apk).mtimeMs >= state.startedAtMs, 'Stale APK');
  const java = 'C:/Program Files/Android/Android Studio/jbr/bin/java.exe';
  const bt = 'C:/Users/17900/AppData/Local/Android/Sdk/build-tools/37.0.0';
  const run = (file, args) => execFileSync(file, args, { encoding: 'utf8', maxBuffer: 32 * 1024 * 1024 });
  const signature = run(java, ['-jar', path.join(bt, 'lib/apksigner.jar'), 'verify',
    '--verbose', '--print-certs', '--min-sdk-version', '28', apk]);
  const certificate = '30ded7ab47342f2b3a4746f42c37544cdd6ed181d1e257c37d3c3cc93756a97e';
  assert(signature.includes(`certificate SHA-256 digest: ${certificate}`), 'Wrong signing certificate');
  assert(signature.includes('Verified using v2 scheme (APK Signature Scheme v2): true'));
  const alignment = run(path.join(bt, 'zipalign.exe'), ['-c', '-p', '4', apk]);
  const badging = run(path.join(bt, 'aapt.exe'), ['dump', 'badging', apk]);
  assert.match(badging, /package: name='io\.dushu\.car' versionCode='375' versionName='1\.4\.2'/);
  assert(badging.includes("application-label:'Apple CarPlay'"));
  assert(badging.includes("uses-permission: name='android.car.permission.CAR_VENDOR_EXTENSION'"));
  assert(badging.includes("uses-library-not-required:'android.car'"));
  const manifest = run(path.join(bt, 'aapt.exe'), ['dump', 'xmltree', apk, 'AndroidManifest.xml']);
  assert(!manifest.includes('REQUEST_INSTALL_PACKAGES'));
  assert(!manifest.includes('sharedUserId'));
  assert(!/android:debuggable[^\n]*0xffffffff/.test(manifest));

  // Parse ordinary APK ZIP entries in memory, without executing/extracting target code.
  const zip = fs.readFileSync(apk);
  let eocd = -1;
  for (let offset = zip.length - 22; offset >= Math.max(0, zip.length - 65557); offset--) {
    if (zip.readUInt32LE(offset) === 0x06054b50 && offset + 22 + zip.readUInt16LE(offset + 20) === zip.length) {
      eocd = offset; break;
    }
  }
  assert(eocd >= 0, 'Missing ZIP EOCD');
  const count = zip.readUInt16LE(eocd + 10);
  let cursor = zip.readUInt32LE(eocd + 16);
  const names = [], dex = [];
  for (let index = 0; index < count; index++) {
    assert.equal(zip.readUInt32LE(cursor), 0x02014b50);
    const method = zip.readUInt16LE(cursor + 10);
    const packed = zip.readUInt32LE(cursor + 20), size = zip.readUInt32LE(cursor + 24);
    const length = zip.readUInt16LE(cursor + 28), extra = zip.readUInt16LE(cursor + 30), comment = zip.readUInt16LE(cursor + 32);
    const local = zip.readUInt32LE(cursor + 42);
    const name = zip.subarray(cursor + 46, cursor + 46 + length).toString('utf8');
    names.push(name);
    assert(!/libdbplayadb|libdbplaybusybox|assets\/sponsor\/|assets\/cluster-themes\//.test(name), `Removed asset present: ${name}`);
    if (/^classes\d*\.dex$/.test(name)) {
      assert.equal(zip.readUInt32LE(local), 0x04034b50);
      const start = local + 30 + zip.readUInt16LE(local + 26) + zip.readUInt16LE(local + 28);
      const payload = zip.subarray(start, start + packed);
      assert(method === 0 || method === 8);
      const bytes = method === 8 ? zlib.inflateRawSync(payload) : payload;
      assert.equal(bytes.length, size);
      assert.equal(bytes.subarray(0, 3).toString('ascii'), 'dex');
      dex.push(bytes);
    }
    cursor += 46 + length + extra + comment;
  }
  assert(dex.length > 0);
  const has = marker => dex.some(bytes => bytes.includes(Buffer.from(marker, 'utf8')));
  const required = [
    'Lynk&Co', 'immersive_navigation_enabled', 'immersive_navigation_card', 'window_multi_touch pointers=',
    'com.stewie.carplay.hudbridge.ICarPlayHudBridge', 'DBPLAY_LYNK_BRIDGE_V1', 'DBPLAY_LYNK_LANES_V1', 'localApplied=',
    'immersive_glass_color', 'immersive_glass_transparency', '三卡片颜色与透明度',
    '投屏仪表', '沉浸式导航（与仪表投屏互斥）', '使用车机麦克风', '使用无损传输',
    'higher_quality_media', '当前音频流规格', 'car_vehicle_read_safety', 'active_reading', 'disabled_reason',
    '读取车辆状态', '上次车辆读取未正常结束', 'geely-vehicle-status', 'geely-standard-car-sdk',
    '车辆读取异常，已自动关闭', 'android.car.hardware.property.CarPropertyManager', 'getPropertyList',
    'StartVehicleStatusUpdates', 'VehicleStatusUpdate', 'StopVehicleStatusUpdates',
    'iap2 rx=0xa100 vehicle-status', 'iap2 tx=0xa101 vehicle-status', 'iap2 rx=0xa102 vehicle-status',
  ];
  for (const marker of required) assert(has(marker), `Required implementation marker missing: ${marker}`);
  for (const marker of ['赞助 DBPlay', 'has_seen_sponsor_prompt_v1', 'DBPlay-HUD-OVERLAY-PROBE', 'HudOverlayProbe',
    '高级通道映射', '试听当前媒体通道', '试听当前导航通道', '导航卡横向位置：', '导航卡纵向位置：',
    '显示主页导航卡片', '允许无导航时手动开启']) assert(!has(marker), `Removed UI/probe remains: ${marker}`);
  const mappingFile = 'car/app/build/outputs/mapping/release/mapping.txt';
  const mappings = [...fs.readFileSync(mappingFile, 'utf8').matchAll(/^(com\.dbtool\.carplay\.geely\.vehicle\.[^\s]+) -> ([^\s]+):$/gm)];
  // Mapping also lists deleted classes and R8-created lambdas, neither of which is an original
  // surviving class covered by -keepnames. Do not mistake REMOVED placeholders for live names.
  const removed = mappings.filter(match => match[2].startsWith('R8$$REMOVED$$CLASS$$'));
  const synthetic = mappings.filter(match => match[1].includes('$$ExternalSynthetic'));
  const mapped = mappings.filter(match => !removed.includes(match) && !synthetic.includes(match));
  assert(mapped.length > 0, 'No surviving vehicle classes in R8 mapping');
  for (const match of mapped) assert.equal(match[2], match[1], `Reader namespace obfuscated: ${match[1]}`);
  for (const name of ['GeelyProtectedVehicleClient', 'GeelyStandardVehiclePropertyClient', 'GeelyVehiclePropertyClientReflection']) {
    assert(has(`Lcom/dbtool/carplay/geely/vehicle/${name};`), `Reader class absent from DEX: ${name}`);
  }
  const filename = item.outputFile;
  const basename = filename.slice(0, -4);
  const destination = path.join(deliveryDirectory, filename);
  assert(!fs.existsSync(destination), 'Refuse to overwrite APK');
  const proof = path.join(deliveryDirectory, '验证记录', basename);
  assert(!fs.existsSync(proof), 'Refuse to overwrite proof directory');
  fs.mkdirSync(proof, { recursive: true });
  const proofFiles = [];
  const copy = (from, relative) => {
    const to = path.join(proof, relative);
    fs.mkdirSync(path.dirname(to), { recursive: true });
    fs.copyFileSync(from, to, fs.constants.COPYFILE_EXCL);
    assert.equal(sha(to), sha(from));
    proofFiles.push({ path: relative.replaceAll('\\', '/'), sha256: sha(to) });
  };
  for (const row of state.tests.files) copy(row.source, row.destination);
  copy(stateFile, 'release-inputs.json');
  copy(state.testLog, 'release-tests.log');
  copy(releaseLog, 'release-build.log');
  copy(metadataFile, 'output-metadata.json');
  copy(mappingFile, 'r8-mapping.txt');
  copy(__filename, 'verify-vehicle-read-safety-release.cjs');
  for (const [name, text] of Object.entries({ 'signature.txt': signature, 'zipalign.txt': alignment,
    'badging.txt': badging, 'manifest.txt': manifest, 'apk-entries.txt': names.join('\n') })) {
    fs.writeFileSync(path.join(proof, name), text, { flag: 'wx' });
  }
  fs.copyFileSync(apk, destination, fs.constants.COPYFILE_EXCL);
  const digest = sha(apk);
  assert.equal(sha(destination), digest);
  const record = {
    file: filename, destination, bytes: fs.statSync(apk).size, sha256: digest,
    product: 'Apple CarPlay', package: 'io.dushu.car', versionName: '1.4.2', versionCode: 375,
    certificateSHA256: certificate, signatureSDK28: true, zipalign: true, releaseNotDebuggable: true,
    vehicleReadDefaultOff: true, defaultOffBasis: 'Source policy/JVM tests; APK markers are presence checks, not runtime proof.',
    vehicleStatusAndSafetyMarkers: required, readerNamesPreserved: mapped.length,
    r8RemovedReaderClasses: removed.map(match => match[1]),
    r8SyntheticReaderClasses: synthetic.map(match => ({ source: match[1], target: match[2] })),
    r8Scope: 'Names of surviving original reader classes are preserved; generated lambdas/inlining can still limit attribution.',
    vendorPermissionDeclaredNotGranted: true, optionalCarLibrary: true,
    removedAdbBusyboxSponsorThemeAssetsAbsent: true, removedHudProbeAbsent: true,
    originalSourceFilesUnchanged: state.originalFilesUnchanged,
    historicalDeliveryFilesUnchanged: state.history.length, frozenBuildInputs: state.inputs.length,
    testModules: state.tests.modules, tests: state.tests.totals, junitFiles: state.tests.files.length,
    testGradleExitCode: 0, releaseGradleExitCode: 0, sourceProject: root, proof,
    shieldProtected: false, installed: false, vehicleAcceptance: false,
    limitations: 'No actual vehicle/iPhone/native-crash recovery acceptance. System kill or power loss can trip next-launch protection.',
    proofFiles,
  };
  writeJson(path.join(proof, 'release-verification.json'), record);
  writeJson(path.join(deliveryDirectory, `${basename}-交付清单.json`), record);
  fs.writeFileSync(path.join(deliveryDirectory, `${basename}-SHA256.txt`), `${digest}  ${filename}\n`, { flag: 'wx' });
  writeJson(path.join(__dirname, 'vehicle-read-safety-release-delivery-20261121.json'), record);
  console.log(JSON.stringify({ destination, bytes: record.bytes, sha256: digest, proof,
    tests: record.tests, readerNamesPreserved: mapped.length,
    originalFilesUnchanged: record.originalSourceFilesUnchanged, historicalFilesUnchanged: state.history.length,
    installed: false, shieldProtected: false }, null, 2));
} else {
  throw new Error('Use preflight after successful tests, then deliver after successful signed release build.');
}
