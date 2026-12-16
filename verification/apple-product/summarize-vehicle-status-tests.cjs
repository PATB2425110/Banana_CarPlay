// Offline JUnit XML accounting. Run only after the listed Gradle test tasks finish successfully.
const fs = require('fs');
const path = require('path');
const assert = require('assert/strict');
const safetyStage = process.argv.includes('--safety');
const modules = [
  'shared', 'car/api', 'car/core-bridge', 'car/platform-android',
  'car/platform-ecarx', 'car/platform-geely', 'car/ui',
];
const totals = { tests: 0, failures: 0, errors: 0, skipped: 0 };
const rows = [];
const added = [];
for (const module of modules) {
  const directory = path.join(module, 'build/test-results/testDebugUnitTest');
  assert(fs.existsSync(directory), `Missing JUnit results: ${module}`);
  const row = { module, suites: 0, tests: 0, failures: 0, errors: 0, skipped: 0 };
  for (const file of fs.readdirSync(directory).filter(name => /^TEST-.*\.xml$/.test(name))) {
    const xml = fs.readFileSync(path.join(directory, file), 'utf8');
    const header = xml.match(/<testsuite\b[^>]*>/)?.[0];
    assert(header, `No suite header: ${file}`);
    const attrs = Object.fromEntries([...header.matchAll(/(\w+)="([^"]*)"/g)].map(match => [match[1], match[2]]));
    for (const key of Object.keys(totals)) {
      assert(/^\d+$/.test(attrs[key]), `Invalid ${key}: ${file}`);
      row[key] += Number(attrs[key]);
      totals[key] += Number(attrs[key]);
    }
    row.suites++;
    if (/VehicleStatus|VehicleTelemetry|FuelVehicle|VehicleRead|geely\.vehicle\./.test(file)) {
      added.push({ module, suite: attrs.name, tests: Number(attrs.tests), failures: Number(attrs.failures), errors: Number(attrs.errors), skipped: Number(attrs.skipped) });
    }
  }
  rows.push(row);
}
assert.equal(totals.failures, 0, 'Unit test failures');
assert.equal(totals.errors, 0, 'Unit test errors');
assert.equal(totals.skipped, 0, 'Skipped unit tests');
const safetySuites = added.filter(row =>
  /VehicleRead|GuardedVehicleStatus|GeelyProtectedVehicle/.test(row.suite));
const result = {
  scope: 'Local JVM tests only; no OEM vehicle reads, installation, or iPhone acceptance.',
  stage: safetyStage ? 'Default-off vehicle-read safety switch, post-edit verification' : 'Vehicle Status integration',
  modules: rows, totals, vehicleStatusSuites: added,
  vehicleStatusTests: added.reduce((sum, suite) => sum + suite.tests, 0),
  safetySuites,
  safetyTests: safetySuites.reduce((sum, suite) => sum + suite.tests, 0),
};
const output = safetyStage ? 'vehicle-read-safety-test-summary-20261121.json' : 'vehicle-status-test-summary-20261120.json';
fs.writeFileSync(path.join(__dirname, output), JSON.stringify(result, null, 2));
console.log(JSON.stringify(result, null, 2));
