// Validate the isolated export using existing local tooling. No signing or APK generation.
const fs = require('fs');
const path = require('path');
const { spawnSync } = require('child_process');
const assert = require('assert/strict');
const base = 'C:/Users/17900/AppData/Local/Temp/opencode/banana-github-upload-20261121';
const plan = JSON.parse(fs.readFileSync(path.join(base, 'upload-plan.json'), 'utf8'));
const hud = plan.snapshots.find(item => item.name === 'Bbanana_HudBridge').path;
const java = 'C:/Program Files/Android/Android Studio/jbr/bin';
const gsonRoot = 'C:/Users/17900/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson';
function files(directory, extension) {
  return fs.readdirSync(directory, { withFileTypes: true }).flatMap(entry => {
    const item = path.join(directory, entry.name);
    return entry.isDirectory() ? files(item, extension) : item.endsWith(extension) ? [item] : [];
  });
}
const gson = files(gsonRoot, '.jar').sort().at(-1);
assert(gson, 'Need cached Gson jar');
const stubs = path.join(hud, 'build/host-stubs');
const classes = path.join(hud, 'build/host-test');
fs.mkdirSync(stubs, { recursive: true });
fs.mkdirSync(classes, { recursive: true });
for (const name of fs.readdirSync(path.join(hud, 'compile-stubs')).filter(name => name.endsWith('.java'))) {
  let text = fs.readFileSync(path.join(hud, 'compile-stubs', name), 'utf8');
  if (name === 'e.java') text = text.replaceAll('return null;', 'return a;');
  if (name === 'k.java') text = text.replaceAll('return false;', 'return e;').replaceAll('return null;', 'return "model-json" + s.g;');
  if (name === 'h.java') text = text.replaceAll('return false;', 'return a;');
  fs.writeFileSync(path.join(stubs, name), text);
}
const sources = [...files(path.join(hud, 'tests/host'), '.java'), ...files(stubs, '.java'), ...files(path.join(hud, 'src'), '.java')];
const output = [];
function run(file, args) {
  const result = spawnSync(file, args, { cwd: hud, encoding: 'utf8', maxBuffer: 8 * 1024 * 1024 });
  if (result.stdout) { process.stdout.write(result.stdout); output.push(result.stdout); }
  if (result.stderr) { process.stdout.write(result.stderr); output.push(result.stderr); }
  assert.equal(result.status, 0, `Exported HudBridge tool failed: ${path.basename(file)}`);
}
run(path.join(java, 'javac.exe'), ['-encoding', 'UTF-8', '-cp', gson, '-d', classes, ...sources]);
for (const test of ['RuntimeTest', 'StatusDeliveryTest', 'ContentDeliveryTest', 'ReadyReplayTest',
  'StartRecoveryTest', 'LaunchTest', 'DiagnosticsTest', 'com.baidu.naviauto.hudbridge.DiagnosticHttpTest',
  'LaneTest', 'LaneConsumerContractTest']) run(path.join(java, 'java.exe'), ['-cp', `${classes};${gson}`, test]);
fs.writeFileSync(path.join(base, 'hud-export-host-tests.log'), output.join(''), { flag: 'wx' });
console.log('EXPORTED_HUDBRIDGE_HOST_EXIT_CODE=0');
