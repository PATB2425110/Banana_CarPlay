const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const assert = require('assert/strict');
const source = path.resolve('docs/OSN2-VEHICLE-API-REFERENCE-20261120.md');
const proof = JSON.parse(fs.readFileSync(
  'C:/Users/17900/AppData/Local/Temp/opencode/osn2-vehicle-api-reference-20261120/final-document-verification.json',
  'utf8',
));
const sha256 = bytes => crypto.createHash('sha256').update(bytes).digest('hex').toUpperCase();
const bytes = fs.readFileSync(source);
assert.equal(proof.exitCode, 0);
assert.equal(proof.docSha256, sha256(bytes));
assert.equal(proof.docBytes, bytes.length);
const now = new Date();
const two = value => String(value).padStart(2, '0');
const stamp = `${now.getFullYear()}${two(now.getMonth() + 1)}${two(now.getDate())}` +
  `${two(now.getHours())}${two(now.getMinutes())}${two(now.getSeconds())}`;
const directory = 'C:/Users/17900/Desktop/饺子互联/Apple CarPlay';
assert(fs.statSync(directory).isDirectory());
const destination = path.join(directory, `OSN2.0-车辆接口与读写方法-${stamp}.md`);
fs.copyFileSync(source, destination, fs.constants.COPYFILE_EXCL);
assert.equal(sha256(fs.readFileSync(destination)), proof.docSha256);
const result = {
  source, destination, bytes: bytes.length, sha256: proof.docSha256,
  selectedCarInterfaceFiles: proof.carInterfaceFiles,
  publicMethodDeclarations: proof.methods, publicFieldsAndConstants: proof.fields,
  validationChecks: proof.checks.length,
  contents: 'Offline OSN2.0 vehicle API reference, not a vehicle-write authorization.',
  apkCreated: false, installed: false,
};
fs.writeFileSync(path.join(__dirname, 'vehicle-api-document-delivery-20261121.json'), JSON.stringify(result, null, 2));
console.log(JSON.stringify(result, null, 2));
