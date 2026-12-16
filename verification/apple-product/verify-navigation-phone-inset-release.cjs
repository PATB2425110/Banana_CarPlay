// UI-only release verification. Never installs, mutates the original project, or overwrites delivery.
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const zlib = require('zlib');
const assert = require('assert/strict');
const { execFileSync } = require('child_process');
const root = path.resolve(__dirname, '../..');
process.chdir(root);
const statusLanes = process.argv.includes('--status-lanes');
const stage = statusLanes ? 'navigation-status-lanes' : 'navigation-phone-inset';
const temporary = `C:/Users/17900/AppData/Local/Temp/opencode/${stage}-20261121`;
const json = file => JSON.parse(fs.readFileSync(file, 'utf8').replace(/^\uFEFF/, ''));
const sha = file => crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex').toUpperCase();
const writeJson = (file, value) => fs.writeFileSync(file, JSON.stringify(value, null, 2), { flag: 'wx' });
const stateFile = path.join(temporary, 'release-preflight.json');
const output = path.dirname(json(path.join(__dirname, 'vehicle-read-safety-release-delivery-20261121.json')).destination);
const allowed = (statusLanes ? [
  'car/ui/src/main/java/com/dbtool/carplay/ui/screens/ImmersiveGlassCards.kt',
  'car/ui/src/main/java/com/dbtool/carplay/ui/screens/ImmersiveGlassCardLayout.kt',
  'car/ui/src/main/java/com/dbtool/carplay/ui/screens/GlassLaneGeometry.kt',
  'car/ui/src/main/java/com/dbtool/carplay/ui/screens/OsnNavigationIcons.kt',
  'car/ui/src/main/java/com/dbtool/carplay/ui/screens/SettingsScreen.kt',
  'car/ui/src/test/java/com/dbtool/carplay/ui/screens/ImmersiveGlassCardsTest.kt',
  'car/ui/src/test/java/com/dbtool/carplay/ui/screens/PhoneStatusCardTest.kt',
  'car/ui/src/test/java/com/dbtool/carplay/ui/screens/GlassLaneGeometryTest.kt',
  'car/ui/src/test/java/com/dbtool/carplay/ui/screens/OsnNavigationIconsTest.kt',
] : [
  'car/ui/src/main/java/com/dbtool/carplay/ui/screens/ImmersiveGlassCards.kt',
  'car/ui/src/main/java/com/dbtool/carplay/ui/screens/ImmersiveGlassCardLayout.kt',
  'car/ui/src/main/java/com/dbtool/carplay/ui/screens/ImmersiveGlassAppearanceSettings.kt',
  'car/ui/src/main/java/com/dbtool/carplay/ui/screens/SettingsScreen.kt',
  'car/ui/src/test/java/com/dbtool/carplay/ui/screens/ImmersiveGlassCardsTest.kt',
  'car/ui/src/test/java/com/dbtool/carplay/ui/screens/PhoneStatusCardTest.kt',
  'car/core-bridge/src/test/java/com/dbtool/carplay/bridge/ProductionHudProbeRemovalTest.kt',
]).sort();
function original() {
  const rows = json('verification/immersive/original-source-manifest.json');
  for (const row of rows) assert.equal(sha(path.join('C:/Users/17900/dbplay-build/DBPlay-dev', row.path)), row.sha256);
  return rows.length;
}
function tests() {
  const modules = [], evidence = [];
  const totals = { tests: 0, failures: 0, errors: 0, skipped: 0 };
  for (const module of ['shared', 'car/api', 'car/core-bridge', 'car/platform-android', 'car/platform-ecarx',
    'car/platform-geely', 'car/ui', 'car/app']) {
    const directory = path.join(module, 'build/test-results/testDebugUnitTest');
    const row = { module, suites: 0, tests: 0, failures: 0, errors: 0, skipped: 0 };
    for (const name of fs.readdirSync(directory).filter(name => /^TEST-.*\.xml$/.test(name))) {
      const file = path.join(directory, name);
      const header = fs.readFileSync(file, 'utf8').match(/<testsuite\b[^>]*>/)?.[0];
      assert(header);
      const attrs = Object.fromEntries([...header.matchAll(/(\w+)="([^"]*)"/g)].map(match => [match[1], match[2]]));
      for (const key of Object.keys(totals)) {
        assert(/^\d+$/.test(attrs[key]));
        row[key] += Number(attrs[key]);
        totals[key] += Number(attrs[key]);
      }
      row.suites++;
      evidence.push({ file, module, name, sha256: sha(file) });
    }
    assert(row.suites > 0);
    modules.push(row);
  }
  assert.equal(totals.failures + totals.errors + totals.skipped, 0);
  assert.equal(totals.tests, statusLanes ? 2477 : 2472);
  return { scope: 'Eight-module local JVM tests; no Android pixel/vehicle acceptance.',
    totals, modules, evidence };
}
function textLog(file) {
  const bytes = fs.readFileSync(file);
  return bytes.subarray(0, 2).equals(Buffer.from([0xFF, 0xFE])) ? bytes.toString('utf16le') : bytes.toString('utf8');
}
function checkedLog(file) {
  const text = textLog(file);
  assert(text.includes('BUILD SUCCESSFUL') && !text.includes('BUILD FAILED'));
  return { path: file, result: text.match(/BUILD SUCCESSFUL[^\r\n]*/)?.[0],
    tasks: text.match(/\d+ actionable tasks:[^\r\n]*/)?.[0], exitCode: 0 };
}
const mode = process.argv[2];
if (mode === 'preflight') {
  const before = json(path.join(temporary, 'before-source-manifest.json'));
  const changed = before.filter(row => sha(row.path) !== row.sha256).map(row => row.path).sort();
  assert.deepEqual(changed, allowed, `Changes extend outside the ${allowed.length} authorized UI/test files`);
  const result = tests();
  const testLog = checkedLog(path.join(temporary, statusLanes ? 'full-tests.log' : 'final-tests.log'));
  assert.equal(testLog.tasks, '182 actionable tasks: 182 executed');
  const history = fs.readdirSync(output, { withFileTypes: true }).filter(entry => entry.isFile())
    .map(entry => ({ path: entry.name, sha256: sha(path.join(output, entry.name)) }));
  const state = {
    startedAtMs: Date.now(), sourceInputs: before.map(row => ({ path: row.path, sha256: sha(row.path) })),
    changed, history, tests: result, testLog, originalFilesUnchanged: original(),
  };
  writeJson(stateFile, state);
  writeJson(path.join(__dirname, `${stage}-test-summary-20261121.json`), {
    scope: result.scope, totals: result.totals, modules: result.modules, log: testLog, changedSourceFiles: changed,
  });
  console.log(JSON.stringify({ tests: result.totals, modules: result.modules, testLog, changed,
    frozenSourceInputs: state.sourceInputs.length, historicalFiles: history.length,
    originalFilesUnchanged: state.originalFilesUnchanged }, null, 2));
} else if (mode === 'deliver') {
  const state = json(stateFile);
  for (const row of state.sourceInputs) assert.equal(sha(row.path), row.sha256, `Build input changed: ${row.path}`);
  for (const row of state.tests.evidence) assert.equal(sha(row.file), row.sha256);
  for (const row of state.history) assert.equal(sha(path.join(output, row.path)), row.sha256);
  assert.equal(original(), state.originalFilesUnchanged);
  const releaseLog = checkedLog(path.join(temporary, 'release-build.log'));
  const metadataFile = 'car/app/build/outputs/apk/release/output-metadata.json';
  assert(fs.statSync(metadataFile).mtimeMs >= state.startedAtMs);
  const metadata = json(metadataFile);
  assert.equal(metadata.applicationId, 'io.dushu.car');
  assert.equal(metadata.variantName, 'release');
  assert.equal(metadata.elements.length, 1);
  const item = metadata.elements[0];
  assert.equal(item.versionName, '1.4.2');
  assert.equal(item.versionCode, 375);
  assert.match(item.outputFile, /^AppleCarPlay-1\.4\.2-375-\d{12}\.apk$/);
  const apk = path.join(path.dirname(metadataFile), item.outputFile);
  assert(fs.statSync(apk).mtimeMs >= state.startedAtMs);
  const version = fs.readFileSync('car/app/version.properties', 'utf8');
  assert.match(version, /^versionName=1\.4\.2\r?$/m);
  assert.match(version, /^versionCode=375\r?$/m);
  const bt = 'C:/Users/17900/AppData/Local/Android/Sdk/build-tools/37.0.0';
  const java = 'C:/Program Files/Android/Android Studio/jbr/bin/java.exe';
  const run = (file, args) => execFileSync(file, args, { encoding: 'utf8', maxBuffer: 32 * 1024 * 1024 });
  const signature = run(java, ['-jar', path.join(bt, 'lib/apksigner.jar'), 'verify', '--verbose',
    '--print-certs', '--min-sdk-version', '28', apk]);
  const certificate = '30ded7ab47342f2b3a4746f42c37544cdd6ed181d1e257c37d3c3cc93756a97e';
  assert(signature.includes(`certificate SHA-256 digest: ${certificate}`));
  assert(signature.includes('Verified using v2 scheme (APK Signature Scheme v2): true'));
  const alignment = run(path.join(bt, 'zipalign.exe'), ['-c', '-p', '4', apk]);
  const badging = run(path.join(bt, 'aapt.exe'), ['dump', 'badging', apk]);
  assert(badging.includes("application-label:'Apple CarPlay'"));
  assert.match(badging, /package: name='io\.dushu\.car' versionCode='375' versionName='1\.4\.2'/);
  assert(badging.includes("uses-library-not-required:'android.car'"));
  const manifest = run(path.join(bt, 'aapt.exe'), ['dump', 'xmltree', apk, 'AndroidManifest.xml']);
  assert(!manifest.includes('REQUEST_INSTALL_PACKAGES') && !manifest.includes('sharedUserId'));
  assert(!/android:debuggable[^\n]*0xffffffff/.test(manifest));
  const zip = fs.readFileSync(apk);
  let end = -1;
  for (let i = zip.length - 22; i >= Math.max(0, zip.length - 65557); i--) {
    if (zip.readUInt32LE(i) === 0x06054b50 && i + 22 + zip.readUInt16LE(i + 20) === zip.length) {
      end = i; break;
    }
  }
  assert(end >= 0);
  const count = zip.readUInt16LE(end + 10);
  let cursor = zip.readUInt32LE(end + 16);
  const names = [], dex = [];
  for (let n = 0; n < count; n++) {
    assert.equal(zip.readUInt32LE(cursor), 0x02014b50);
    const method = zip.readUInt16LE(cursor + 10), packed = zip.readUInt32LE(cursor + 20);
    const size = zip.readUInt32LE(cursor + 24), length = zip.readUInt16LE(cursor + 28);
    const extra = zip.readUInt16LE(cursor + 30), comment = zip.readUInt16LE(cursor + 32);
    const local = zip.readUInt32LE(cursor + 42);
    const name = zip.subarray(cursor + 46, cursor + 46 + length).toString('utf8');
    names.push(name);
    assert(!/libdbplayadb|libdbplaybusybox|assets\/sponsor\/|assets\/cluster-themes\//.test(name));
    if (/^classes\d*\.dex$/.test(name)) {
      assert.equal(zip.readUInt32LE(local), 0x04034b50);
      const begin = local + 30 + zip.readUInt16LE(local + 26) + zip.readUInt16LE(local + 28);
      const raw = zip.subarray(begin, begin + packed);
      assert(method === 0 || method === 8);
      const data = method === 8 ? zlib.inflateRawSync(raw) : raw;
      assert.equal(data.length, size);
      dex.push(data);
    }
    cursor += 46 + length + extra + comment;
  }
  const has = marker => dex.some(bytes => bytes.includes(Buffer.from(marker, 'utf8')));
  for (const marker of [
    '液态玻璃导航与音乐卡片', '卡片颜色与透明度', '完整双卡需要至少662像素高度',
    ...(statusLanes ? ['百分比三行右对齐', '信号与电池图标同宽', '与大转向指示相同的实心箭头'] :
      ['手机信号0.7倍', '百分比0.8倍']),
    'immersive_glass_color', 'immersive_glass_transparency',
    'car_vehicle_read_safety', '读取车辆状态', 'Lynk&Co', 'DBPLAY_LYNK_BRIDGE_V1', 'DBPLAY_LYNK_LANES_V1',
    'window_multi_touch pointers=', 'localApplied=', '当前音频流规格',
  ]) assert(has(marker), `Required APK marker missing: ${marker}`);
  for (const marker of ['三卡片颜色与透明度', '三张卡片共用底色', '手机卡550×100', 'HudOverlayProbe',
    'DBPlay-HUD-OVERLAY-PROBE', 'has_seen_sponsor_prompt_v1']) assert(!has(marker), `Old UI/probe remains: ${marker}`);
  if (statusLanes) {
    assert(!has('手机信号0.7倍'), 'Old two-row phone status description remains');
    const ui = fs.readFileSync('car/ui/src/main/java/com/dbtool/carplay/ui/screens/ImmersiveGlassCards.kt', 'utf8');
    const row = ui.split('private fun drawLanes(')[1]?.split('private fun glass(')[0];
    assert(row && row.includes('icons.drawLane(') && !row.includes('cubicTo'));
    assert(ui.includes('coverPlaceholderLeft(ink.left, ink.right)'));
    const icons = fs.readFileSync('car/ui/src/main/java/com/dbtool/carplay/ui/screens/OsnNavigationIcons.kt', 'utf8');
    assert(!icons.includes('R.drawable.osn_lane_'));
  }
  const basename = item.outputFile.slice(0, -4);
  const destination = path.join(output, item.outputFile);
  const proof = path.join(output, '验证记录', basename);
  assert(!fs.existsSync(destination) && !fs.existsSync(proof), 'Refuse historical overwrite');
  fs.mkdirSync(proof, { recursive: true });
  const frozen = [];
  function copy(file, relative) {
    const target = path.join(proof, relative);
    fs.mkdirSync(path.dirname(target), { recursive: true });
    fs.copyFileSync(file, target, fs.constants.COPYFILE_EXCL);
    assert.equal(sha(file), sha(target));
    frozen.push({ path: relative.replaceAll('\\', '/'), sha256: sha(target) });
  }
  for (const row of state.tests.evidence) copy(row.file, path.join('junit', row.module, row.name));
  copy(stateFile, 'release-preflight.json');
  copy(state.testLog.path, 'final-tests.log');
  copy(releaseLog.path, 'release-build.log');
  copy(metadataFile, 'output-metadata.json');
  copy('car/app/build/outputs/mapping/release/mapping.txt', 'r8-mapping.txt');
  copy(__filename, 'verify-navigation-layout-release.cjs');
  for (const file of allowed) copy(file, path.join('source-delta', file));
  for (const [name, text] of Object.entries({ 'signature.txt': signature, 'zipalign.txt': alignment,
    'badging.txt': badging, 'manifest.txt': manifest, 'apk-entries.txt': names.join('\n') })) {
    fs.writeFileSync(path.join(proof, name), text, { flag: 'wx' });
  }
  fs.copyFileSync(apk, destination, fs.constants.COPYFILE_EXCL);
  assert.equal(sha(apk), sha(destination));
  const record = { file: item.outputFile, destination, sha256: sha(apk), bytes: fs.statSync(apk).size,
    product: 'Apple CarPlay', package: 'io.dushu.car', versionName: '1.4.2', versionCode: 375,
    certificateSHA256: certificate, signatureSDK28: true, zipalign: true, tests: state.tests.totals,
    testModules: state.tests.modules, testLog: state.testLog, releaseLog, changedSourceFiles: state.changed,
    originalSourceFilesUnchanged: state.originalFilesUnchanged, historicalDeliveryFilesUnchanged: state.history.length,
    allOtherFrozenInputsUnchanged: true, proof, frozen, shieldProtected: false, installed: false,
    visualAndVehicleAcceptance: false, vehicleStatusHandshakeFixIncluded: false,
    warning: 'Keep vehicle-state reading OFF. Known iPhone IdentificationRejected with optional A1 declarations is not fixed by this UI-only release.',
  };
  writeJson(path.join(proof, 'delivery.json'), record);
  writeJson(path.join(output, `${basename}-交付清单.json`), record);
  fs.writeFileSync(path.join(output, `${basename}-SHA256.txt`), `${record.sha256}  ${record.file}\n`, { flag: 'wx' });
  writeJson(path.join(__dirname, `${stage}-delivery-20261121.json`), record);
  console.log(JSON.stringify({ file: record.file, destination, sha256: record.sha256, bytes: record.bytes,
    tests: record.tests, releaseLog, originalFilesUnchanged: record.originalSourceFilesUnchanged,
    historicalFilesUnchanged: record.historicalDeliveryFilesUnchanged, proof,
    warning: record.warning }, null, 2));
} else throw Error('Use preflight after tests, then deliver after release succeeds.');
