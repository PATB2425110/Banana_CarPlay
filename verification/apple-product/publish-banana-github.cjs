// Push approved isolated source snapshots and original APKs to the owner's PRIVATE repositories.
// Credentials stay in gh's existing keyring; never request/print/store a token.
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const { spawnSync } = require('child_process');
const assert = require('assert/strict');
const base = 'C:/Users/17900/AppData/Local/Temp/opencode/banana-github-upload-20261121';
const plan = JSON.parse(fs.readFileSync(path.join(base, 'upload-plan.json'), 'utf8'));
const gh = 'C:/Users/17900/AppData/Local/Temp/opencode/gh-2.105.0/bin/gh.exe';
const git = 'C:/Users/17900/AppData/Local/Programs/WorkBuddy/resources/vendor/PortableGit/cmd/git.exe';
const sha = file => crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex').toUpperCase();
const selected = process.argv[2];
assert(['Banana_CarPlay', 'Bbanana_HudBridge'].includes(selected), 'Select one approved repository');
const project = plan.snapshots.find(item => item.name === selected);
const release = plan.releases.find(item => item.repository === selected);
const fullName = `${plan.owner}/${selected}`;
const cwd = project.path;
function run(file, args, options = {}) {
  const result = spawnSync(file, args, {
    cwd, encoding: 'utf8', maxBuffer: 16 * 1024 * 1024,
    env: { ...process.env, GIT_TERMINAL_PROMPT: '0' }, ...options,
  });
  assert.equal(result.status, 0, `${path.basename(file)} ${args[0]} failed: ${result.stderr || result.stdout}`);
  return result.stdout;
}
function g(args) { return run(git, args); }
const identity = JSON.parse(run(gh, ['api', 'user']));
assert.equal(identity.login, plan.owner, 'Active GitHub identity changed');
const repository = JSON.parse(run(gh, ['api', `repos/${fullName}`]));
assert.equal(repository.private, true, 'Refuse to publish to a non-private repository');
assert.equal(repository.owner.login, plan.owner);
assert.equal(repository.name, selected);
assert(!fs.existsSync(path.join(cwd, '.git')), 'Refuse to initialize an existing git repository');
assert.equal(sha(release.source), release.sha256, 'Original signed APK changed');

const manifestFile = path.join(cwd, 'SOURCE-SNAPSHOT.json');
const snapshot = JSON.parse(fs.readFileSync(manifestFile, 'utf8'));
if (selected === 'Banana_CarPlay') {
  const fixture = snapshot.files.find(row => row.path.endsWith('/BlockGateTest.kt'));
  fixture.sha256 = sha(path.join(cwd, fixture.path));
  fixture.bytes = fs.statSync(path.join(cwd, fixture.path)).size;
  fixture.unchangedBytes = false;
  snapshot.transformations.push({
    path: fixture.path, kind: 'VIN-mask-assertion-updated-to-match-synthetic-fixture',
  });
  fs.writeFileSync(manifestFile, JSON.stringify(snapshot, null, 2));
}
for (const row of snapshot.files) assert.equal(sha(path.join(cwd, row.path)), row.sha256, `Snapshot changed: ${row.path}`);

function carTests() {
  const totals = { tests: 0, failures: 0, errors: 0, skipped: 0 };
  const modules = [];
  for (const module of ['shared', 'car/api', 'car/core-bridge', 'car/platform-android', 'car/platform-ecarx',
    'car/platform-geely', 'car/ui', 'car/app']) {
    const directory = path.join(cwd, module, 'build/test-results/testDebugUnitTest');
    const row = { module, suites: 0, tests: 0, failures: 0, errors: 0, skipped: 0 };
    for (const file of fs.readdirSync(directory).filter(file => /^TEST-.*\.xml$/.test(file))) {
      const header = fs.readFileSync(path.join(directory, file), 'utf8').match(/<testsuite\b[^>]*>/)?.[0];
      assert(header);
      const attrs = Object.fromEntries([...header.matchAll(/(\w+)="([^"]*)"/g)].map(match => [match[1], match[2]]));
      for (const key of Object.keys(totals)) {
        assert(/^\d+$/.test(attrs[key]));
        row[key] += Number(attrs[key]);
        totals[key] += Number(attrs[key]);
      }
      row.suites++;
    }
    assert(row.suites > 0);
    modules.push(row);
  }
  assert.equal(totals.tests, 2468);
  assert.equal(totals.failures + totals.errors + totals.skipped, 0);
  const logFile = path.join(base, 'carplay-export-tests-final.log');
  const bytes = fs.readFileSync(logFile);
  const log = bytes.subarray(0, 2).equals(Buffer.from([0xFF, 0xFE])) ? bytes.toString('utf16le') : bytes.toString('utf8');
  assert(log.includes('BUILD SUCCESSFUL') && !log.includes('BUILD FAILED'));
  return {
    kind: 'Isolated sanitized upload-source validation, after VIN-mask fixture adjustment',
    totals, modules, gradleExitCode: 0,
    result: log.match(/BUILD SUCCESSFUL[^\r\n]*/)?.[0],
    tasks: log.match(/\d+ actionable tasks:[^\r\n]*/)?.[0],
    earlierExportFailure: 'Only the exported BlockGateTest masked-VIN expectation was stale after replacing a real VIN; fixed in upload copy, then all eight modules rerun. Original product source/APK unchanged.',
    deviceAcceptance: false,
  };
}
function hudTests() {
  const log = fs.readFileSync(path.join(base, 'hud-export-host-tests.log'), 'utf8');
  const suites = log.split(/\r?\n/).filter(line => line.startsWith('PASS:'));
  assert.equal(suites.length, 10);
  const assertions = suites.reduce((sum, line) => sum + Number(line.match(/^PASS: (\d+)/)?.[1]), 0);
  assert.equal(assertions, 679);
  return {
    kind: 'Isolated upload-source host regression, platform/Binder/state models only',
    suites, assertions, exitCode: 0, deviceAcceptance: false,
  };
}
const tests = selected === 'Banana_CarPlay' ? carTests() : hudTests();
fs.mkdirSync(path.join(cwd, 'verification'), { recursive: true });
fs.writeFileSync(path.join(cwd, 'verification/upload-source-tests.json'), JSON.stringify(tests, null, 2), { flag: 'wx' });
g(['init', '-b', 'main']);
g(['config', '--local', 'user.name', plan.owner]);
g(['config', '--local', 'user.email', `${identity.id}+${plan.owner}@users.noreply.github.com`]);
g(['config', '--local', 'core.autocrlf', 'false']);
g(['config', '--local', 'core.longpaths', 'true']);
g(['add', '--all']);
const staged = g(['diff', '--cached', '--name-only', '-z']).split('\0').filter(Boolean);
const deny = /(?:^|\/)(?:offline-mfi|keystore|signing|build|\.gradle|\.kotlin)(?:\/|$)|(?:^|\/)(?:local\.properties|keystore\.properties|\.env(?:\..*)?)$|\.(?:pk8|p12|pfx|jks|keystore|pem|key|dpapi|log|apk|idsig)$/i;
for (const file of staged) assert(!deny.test(file), `Sensitive/generated file staged: ${file}`);
assert(staged.includes('README.md') && staged.includes('SOURCE-SNAPSHOT.json'));
if (selected === 'Banana_CarPlay') {
  for (const file of ['LICENSE', 'car/app/proguard-rules.pro', 'gradle/wrapper/gradle-wrapper.jar',
    'car/platform-ecarx/libs/ecarx.adaptapi.jar']) assert(staged.includes(file), `Required source missing: ${file}`);
}
g(['commit', '-m', selected === 'Banana_CarPlay' ?
  'chore(import): 导入CarPlay车辆读取安全版私有源码快照' : 'chore(import): 导入踏板0.13私有源码快照']);
const sourceCommit = g(['rev-parse', 'HEAD']).trim();
const isCar = selected === 'Banana_CarPlay';
const notes = isCar ? `# Apple CarPlay 1.4.2 / code375 / 202611210125

私有仓库备份；产品仍为Apple CarPlay，包名io.dushu.car、原签名证书不变。

- 原签名Release，未加固；人工覆盖安装，不卸载／清数据／重新配对。
- 燃油车Vehicle Status订阅及默认关闭的车辆读取开关；异常退出后下次启动保护性关闭。
- 设置→车机→车辆状态读取，确认后手动重连。未知数据不填0；无车控setter／权限绕过。
- 原产品测试2468项通过；上传源码副本重新运行8模块2468项，0失败／错误／跳过。
- 尚未实车／iPhone／native恢复验收，不保证厂商SDK不崩溃；系统杀进程或断电也可能触发保护。
- 仓库所有者已明确确认APK中的MFi身份为公开测试身份，并授权上传原APK。本Release仅在私有仓库保存；源码不提交单独密钥文件或应用签名材料。

SHA256: \`${release.sha256}\`
` : `# 饺子踏板 0.13 / code13

私有源码及原签名APK备份，包名com.baidu.naviauto、Stewie Binder接口／原证书不变。

- 再次导航启动状态恢复、清理旧成功收据；首tick不抢跑。
- 上传副本10组host测试679断言通过；既有56项范围检查／DEX／签名验证记录保留。
- 原签名Release，未加固；没有自动安装／清数据，未完成Android／原车仪表实显验收。
- 原smali／第三方材料来源不因私有上传而取得额外公开许可。

SHA256: \`${release.sha256}\`
`;
fs.mkdirSync(path.join(cwd, 'releases'), { recursive: true });
fs.writeFileSync(path.join(cwd, 'releases', `${release.tag}.md`), notes, { flag: 'wx' });
fs.writeFileSync(path.join(cwd, 'releases', `${release.tag}.json`), JSON.stringify({
  repository: fullName, private: true, tag: release.tag, filename: release.filename, sha256: release.sha256,
  bytes: fs.statSync(release.source).size, sourceCommit, tests, installed: false, vehicleAcceptance: false,
  originalSignedApkUnchanged: true, privateApkSigningMaterialUploaded: false,
  carApkPublicTestMfiIdentityAuthorized: isCar,
}, null, 2), { flag: 'wx' });
g(['add', 'releases']);
g(['commit', '-m', isCar ? 'chore(release): 记录1.4.2 (375)车辆读取安全版交付' : 'chore(release): 记录0.13 (13)踏板交付']);
const commit = g(['rev-parse', 'HEAD']).trim();
g(['tag', '-a', release.tag, '-m', release.tag]);
g(['remote', 'add', 'origin', repository.clone_url]);
const auth = ['-c', 'credential.helper=', '-c', `credential.helper=!"${gh}" auth git-credential`];
g([...auth, 'push', '-u', 'origin', 'main']);
g([...auth, 'push', 'origin', `refs/tags/${release.tag}`]);
const assets = path.join(base, 'release-assets', selected);
fs.mkdirSync(assets, { recursive: true });
const apk = path.join(assets, release.filename);
fs.copyFileSync(release.source, apk, fs.constants.COPYFILE_EXCL);
assert.equal(sha(apk), release.sha256);
const sums = path.join(assets, 'SHA256SUMS.txt');
const noteFile = path.join(assets, 'RELEASE-NOTES.md');
fs.writeFileSync(sums, `${release.sha256}  ${release.filename}\n`, { flag: 'wx' });
fs.writeFileSync(noteFile, notes, { flag: 'wx' });
const releaseURL = run(gh, ['release', 'create', release.tag, '--repo', fullName, '--verify-tag',
  '--title', isCar ? 'Apple CarPlay 1.4.2 (375) 车辆读取安全版' : '饺子踏板 0.13 (13)',
  '--notes-file', noteFile, '--latest', apk, sums, noteFile]).trim();
const remote = JSON.parse(run(gh, ['api', `repos/${fullName}`]));
assert.equal(remote.private, true);
assert.equal(remote.default_branch, 'main');
const remoteCommit = JSON.parse(run(gh, ['api', `repos/${fullName}/commits/main`]));
assert.equal(remoteCommit.sha, commit);
const remoteRelease = JSON.parse(run(gh, ['api', `repos/${fullName}/releases/tags/${release.tag}`]));
assert.equal(remoteRelease.draft, false);
const asset = remoteRelease.assets.find(item => item.name === release.filename);
assert(asset && asset.state === 'uploaded', 'APK upload incomplete');
assert.equal(asset.size, fs.statSync(apk).size);
if (asset.digest) assert.equal(asset.digest.toLowerCase(), `sha256:${release.sha256.toLowerCase()}`);
assert.equal(g(['status', '--porcelain']).trim(), '', 'Uploaded source working tree not clean');
const result = {
  repository: fullName, url: remote.html_url, private: remote.private, branch: remote.default_branch,
  sourceCommit, commit, tag: release.tag, releaseURL: remoteRelease.html_url || releaseURL,
  stagedSourceFiles: staged.length, sourceDirectory: cwd, uploadedAPK: release.filename,
  sha256: release.sha256, remoteAssetDigest: asset.digest || null, remoteAssetID: asset.id,
  tests, localOriginalApkSHA256AfterUpload: sha(release.source), uploadedSigningSecrets: false,
  carApkContainsOwnerAuthorizedPublicTestMfiIdentity: isCar,
};
fs.writeFileSync(path.join(base, `${selected}-upload-result.json`), JSON.stringify(result, null, 2), { flag: 'wx' });
console.log(JSON.stringify(result, null, 2));
