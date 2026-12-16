// Run only AFTER the final Gradle command and both --safety summary/manifest commands succeed.
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const assert = require('assert/strict');
const hash = file => crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex').toUpperCase();
const reportDirectory = __dirname;
const readJson = name => JSON.parse(fs.readFileSync(path.join(reportDirectory, name), 'utf8'));
const tests = readJson('vehicle-read-safety-test-summary-20261121.json');
const sources = readJson('vehicle-read-safety-source-manifest-20261121.json');
assert.equal(tests.totals.failures + tests.totals.errors + tests.totals.skipped, 0);
for (const row of sources.files) assert.equal(hash(row.path), row.sha256, `Source changed after manifest: ${row.path}`);
const log = 'C:/Users/17900/AppData/Local/Temp/opencode/vehicle-read-safety-final-verification-20261121.log';
const bytes = fs.readFileSync(log);
const text = bytes.subarray(0, 2).equals(Buffer.from([0xFF, 0xFE])) ?
  bytes.toString('utf16le') : bytes.toString('utf8');
assert.match(text, /BUILD SUCCESSFUL/);
assert.match(text, /141 actionable tasks: 141 executed/);
assert(!text.includes('BUILD FAILED'));

const directory = path.join('C:/Users/17900/AppData/Local/Temp/opencode',
  `vehicle-read-safety-evidence-20261121-${Date.now()}`);
fs.mkdirSync(directory);
const frozen = [];
function copy(source, relative) {
  const destination = path.join(directory, relative);
  fs.mkdirSync(path.dirname(destination), { recursive: true });
  fs.copyFileSync(source, destination, fs.constants.COPYFILE_EXCL);
  const sha256 = hash(source);
  assert.equal(hash(destination), sha256);
  frozen.push({ path: relative.replaceAll('\\', '/'), sha256, bytes: fs.statSync(destination).size });
}
let junitFiles = 0;
for (const module of tests.modules) {
  const input = path.join(module.module, 'build/test-results/testDebugUnitTest');
  const files = fs.readdirSync(input).filter(name => /^TEST-.*\.xml$/.test(name));
  assert.equal(files.length, module.suites);
  for (const file of files) {
    copy(path.join(input, file), path.join('junit', module.module, file));
    junitFiles++;
  }
}
copy(log, 'final-gradle.log');
for (const name of [
  'vehicle-read-safety-test-summary-20261121.json',
  'vehicle-read-safety-source-manifest-20261121.json',
  'vehicle-read-safety-switch-20261121.md',
]) copy(path.join(reportDirectory, name), name);
const result = {
  scope: 'Immutable copies of local JVM/compile evidence, not actual Android/native crash recovery acceptance.',
  directory, junitFiles, totals: tests.totals, frozen,
  apkCreated: false, installed: false,
};
fs.writeFileSync(path.join(directory, 'evidence.json'), JSON.stringify(result, null, 2), { flag: 'wx' });
fs.writeFileSync(path.join(reportDirectory, 'vehicle-read-safety-evidence-20261121.json'), JSON.stringify(result, null, 2));
console.log(JSON.stringify({ directory, junitFiles, files: frozen.length, totals: tests.totals }, null, 2));
