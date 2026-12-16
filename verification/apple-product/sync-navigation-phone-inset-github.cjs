// Update ONLY the approved UI delta in the already-created public CarPlay repository.
// Preserve the sanitized snapshot, existing history/releases, and the private HudBridge repository.
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const { spawnSync } = require('child_process');
const assert = require('assert/strict');
const root = path.resolve(__dirname, '../..');
const statusLanes = process.argv.includes('--status-lanes');
const stage = statusLanes ? 'navigation-status-lanes' : 'navigation-phone-inset';
const temporary = `C:/Users/17900/AppData/Local/Temp/opencode/${stage}-20261121`;
const repositoryDirectory = 'C:/Users/17900/AppData/Local/Temp/opencode/banana-github-upload-20261121/Banana_CarPlay';
const gh = 'C:/Users/17900/AppData/Local/Temp/opencode/gh-2.105.0/bin/gh.exe';
const git = 'C:/Users/17900/AppData/Local/Programs/WorkBuddy/resources/vendor/PortableGit/cmd/git.exe';
const fullName = 'PATB2425110/Banana_CarPlay';
const hudName = 'PATB2425110/Bbanana_HudBridge';
const expectedHead = statusLanes ? '941014773a62e5863240cec7a90be0fce3d3d59d' :
  '64558a42e2f76457b832cdf37f35e41eb332d883';
const expectedHudHead = 'b12c564f7b050c3e49639c96075a1a5df7ad37c0';
const json = file => JSON.parse(fs.readFileSync(file, 'utf8'));
const sha = file => crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex').toUpperCase();
const writeJson = (file, value) => fs.writeFileSync(file, JSON.stringify(value, null, 2), { flag: 'wx' });
const release = json(path.join(__dirname, `${stage}-delivery-20261121.json`));
const summary = json(path.join(__dirname, `${stage}-test-summary-20261121.json`));
const tag = `v1.4.2-375-${release.file.match(/-(\d{12})\.apk$/)[1]}`;
function run(file, args) {
  const result = spawnSync(file, args, { cwd: repositoryDirectory, encoding: 'utf8',
    maxBuffer: 32 * 1024 * 1024, env: { ...process.env, GIT_TERMINAL_PROMPT: '0' } });
  assert.equal(result.status, 0, `${path.basename(file)} ${args[0]} failed: ${result.stderr || result.stdout}`);
  return result.stdout;
}
const api = endpoint => JSON.parse(run(gh, ['api', endpoint]));
const g = args => run(git, args).trim();
function checkRemote() {
  assert.equal(api('user').login, 'PATB2425110');
  const repo = api(`repos/${fullName}`);
  assert.equal(repo.visibility, 'public');
  assert.equal(repo.private, false);
  assert.equal(api(`repos/${hudName}`).private, true);
  assert.equal(api(`repos/${hudName}/commits/main`).sha, expectedHudHead);
  return repo;
}
const warning = '重要：请保持“读取车辆状态”关闭。当前车辆状态能力声明在已报告iPhone上会触发IdentificationRejected；本次仅调整UI，没有修复握手或自动兼容回退。用户已确认关闭后恢复连接。';
const notes = statusLanes ? `# Apple CarPlay 1.4.2 / code375 — 三行手机状态与大转向车道图标

> ${warning}

## 本次修改

- 导航卡右上角从上到下为信号、电池图标、百分比三行，可见右边缘都对齐旧百分比右边缘X518。
- 信号缩至与含电极的电池图标同宽49.6px，并保持原纵横比；电池／百分比仍0.8倍。
- 百分比底部Y100，车道区域164～212，留64px净距，不下移车道，不改两卡位置／大小。
- 车道直行／左右转／左右前／掉头直接复用上方大转向OSN实心vector，不再画旧圆润cubic车道箭头。
- 左／右转为90°折向，所有图形按可见高度／底边归一；空间不足整排一起缩放，不让左转单独变矮。
- 多分支和手机推荐高亮保留；非常规合法角度保留精确方向，用同头部风格折线后备，不捏造方向。
- 无封面音乐音符按字形可见边界在专辑图框水平居中，原纵向位置／音乐控制不变。
- 不改连接、MFi、车辆读取、音频、触摸、111首帧／手势或踏板，不新增视频取样／模糊。

## 验证与安装

- 本地8模块${summary.totals.tests}项JUnit，0失败／错误／跳过；${summary.log.result}，${summary.log.tasks}。
- Release ${release.releaseLog.result}，${release.releaseLog.tasks}；原证书SDK28验签／zipalign通过。
- 原产品名Apple CarPlay／io.dushu.car／1.4.2(code375)／证书不变，签名Release未加固，人工覆盖安装。
- 不先卸载／清数据／重新配对；未自动安装，未Android字体／vector光栅或实车验收。
- 原APK中内置MFi身份由所有者明确确认为公开测试身份并授权上传；不提交独立身份／应用签名材料。

APK：\`${release.file}\`

SHA256：\`${release.sha256}\`
` : `# Apple CarPlay 1.4.2 / code375 — 导航双卡与右上角手机状态

> ${warning}

## 本次布局

- 转向箭头可见底边对齐右侧进入路名字形底部，箭头大小／横向位置不变。
- 信号整体0.7倍；电池图标、闪电与百分比整体0.8倍，导航卡右上角上信号／下电量两行。
- 取消独立手机状态卡和取电电流展示；只移除UI，不改变手机状态订阅／数据来源。
- 音乐卡移到原手机卡位置：左60、顶410、550×252，导航卡仍60/75、550×300，间隔35。
- 长距离必要时缩小字号，为状态列留间距；保留完整数值，路名／车道行和音乐按钮卡内布局不变。
- 不加入实时模糊／视频截图，不改USB／无线／MFi、音频、111首帧保护、触摸隔离或踏板。

## 验证与安装

- 产品原证书／io.dushu.car／1.4.2(code375)保持，签名Release、未加固，人工覆盖安装，不先卸载／清数据／重新配对。
- 本地8模块2472项JUnit，0失败／错误／跳过；BUILD SUCCESSFUL in 41s，182tasks全执行。
- Release BUILD SUCCESSFUL in 1m 3s，338tasks（30执行／308UP-TO-DATE）；SDK28验签及zipalign通过。
- 本地几何及源码守卫不代表Android字体／图标像素或实车验收。
- 原APK中的MFi身份由仓库所有者明确确认为公开测试身份并授权上传；不提交独立身份或应用签名私钥／密码。

APK：\`${release.file}\`

SHA256：\`${release.sha256}\`
`;
const summaryFile = `verification/${stage}-tests.json`;
const publicDoc = statusLanes ? 'docs/NAVIGATION-STATUS-LANES-20261121.md' :
  'docs/NAVIGATION-PHONE-INSET-20261121.md';
const helperFiles = ['README.md', 'SOURCE-SNAPSHOT.json', publicDoc, summaryFile];
const prepFile = path.join(temporary, 'github-prepared.json');
if (process.argv[2] === 'prepare') {
  checkRemote();
  assert.equal(g(['status', '--porcelain']), '', 'Do not overwrite pending repository work');
  assert.equal(g(['rev-parse', 'HEAD']), expectedHead);
  assert.equal(api(`repos/${fullName}/commits/main`).sha, expectedHead, 'Remote changed; review before syncing');
  assert.equal(sha(release.destination), release.sha256);
  const manifestFile = path.join(repositoryDirectory, 'SOURCE-SNAPSHOT.json');
  const manifest = json(manifestFile);
  for (const file of summary.changedSourceFiles) {
    const source = path.join(root, file);
    const content = fs.readFileSync(source, 'utf8');
    assert(!/\bL6T[A-HJ-NPR-Z0-9]{14}\b/.test(content), `Unredacted vehicle fixture in changed file: ${file}`);
    assert(!/\b(?:gh[pousr]_[A-Za-z0-9_]{20,}|github_pat_[A-Za-z0-9_]{20,})\b/.test(content));
    fs.copyFileSync(source, path.join(repositoryDirectory, file));
    const row = manifest.files.find(row => row.path === file);
    assert(row, `New source path outside approved baseline: ${file}`);
    row.sha256 = sha(source);
    row.sourceSHA256 = row.sha256;
    row.bytes = fs.statSync(source).size;
    row.unchangedBytes = true;
  }
  manifest.updates = [...manifest.updates || [], {
    kind: statusLanes ? 'UI-only three-row status, large-arrow lane resources and centered music glyph' :
      'UI-only navigation phone inset and music-card relocation',
    sourceFiles: summary.changedSourceFiles, tag, tests: summary.totals,
    noPrivateDiagnosticsOrSigningMaterial: true,
  }];
  fs.writeFileSync(manifestFile, JSON.stringify(manifest, null, 2));
  const readmeFile = path.join(repositoryDirectory, 'README.md');
  let readme = fs.readFileSync(readmeFile, 'utf8');
  if (statusLanes) {
    const previous = json(path.join(__dirname, 'navigation-phone-inset-delivery-20261121.json'));
    readme = readme.replace(previous.file, release.file).replace(previous.sha256, release.sha256)
      .replace('2472项', `${summary.totals.tests}项`)
      .replace('verification/navigation-phone-inset-tests.json', summaryFile)
      .replace('导航卡右上角两行手机信号／电量；独立手机卡取消，音乐卡上移到60/410。',
        '导航卡右上角信号／电池／百分比三行右对齐；车道复用大转向实心箭头，音乐占位水平居中。')
      .replace('docs/NAVIGATION-PHONE-INSET-20261121.md', publicDoc);
  } else {
    readme = readme.replace('私有维护仓库：', '维护仓库（现已公开）：')
    .replace('AppleCarPlay-1.4.2-375-202611210125.apk', release.file)
    .replace('42775B7FBF1664BDED474D4E532141F038957AEE9D67886E4E1FE2D43045C314', release.sha256)
    .replace('2468项', '2472项').replace('verification/local-test-summary.json', summaryFile)
    .replace('- “读取车辆状态”默认关闭；设置→车机→车辆状态读取，手动确认后重连才启用。',
      `- **${warning}**`)
    .replace('并授权把原APK上传私有Release', '并授权上传原APK，仓库随后按所有者要求改为公开')
    .replace('OEM框架JAR仅为此私有项目的compileOnly编译依赖', 'OEM框架JAR为项目既有compileOnly编译依赖');
  readme = readme.replace('## 当前交付', `## 当前布局\n\n导航卡右上角两行手机信号／电量；独立手机卡取消，音乐卡上移到60/410。详细变更见[本次说明](${publicDoc})。\n\n## 当前交付`);
  }
  assert(readme.includes(warning) && readme.includes(release.file));
  fs.writeFileSync(readmeFile, readme);
  fs.mkdirSync(path.join(repositoryDirectory, 'docs'), { recursive: true });
  fs.writeFileSync(path.join(repositoryDirectory, publicDoc), notes, { flag: 'wx' });
  const localTestSummary = {
    scope: summary.scope, totals: summary.totals, modules: summary.modules,
    buildResult: summary.log.result, tasks: summary.log.tasks, exitCode: 0,
    changedSourceFiles: summary.changedSourceFiles, knownConnectionIssueNotFixed: warning,
  };
  writeJson(path.join(repositoryDirectory, summaryFile), localTestSummary);
  for (const row of manifest.files) assert.equal(sha(path.join(repositoryDirectory, row.path)), row.sha256);
  const allowed = [...summary.changedSourceFiles, ...helperFiles].sort();
  writeJson(prepFile, { baseCommit: expectedHead, allowed,
    files: allowed.map(file => ({ path: file, sha256: sha(path.join(repositoryDirectory, file)) })) });
  console.log(JSON.stringify({ repository: fullName, visibility: 'public', changedPaths: allowed,
    testResult: summary.totals, tag, warning }, null, 2));
} else if (process.argv[2] === 'publish') {
  const prep = json(prepFile);
  checkRemote();
  assert.equal(g(['rev-parse', 'HEAD']), expectedHead);
  assert.equal(api(`repos/${fullName}/commits/main`).sha, expectedHead);
  for (const row of prep.files) assert.equal(sha(path.join(repositoryDirectory, row.path)), row.sha256);
  assert.equal(sha(release.destination), release.sha256);
  // The exported repository is recompiled/tested before any commit or push.
  const exportedModules = [];
  const total = { tests: 0, failures: 0, errors: 0, skipped: 0 };
  for (const module of summary.modules) {
    const directory = path.join(repositoryDirectory, module.module, 'build/test-results/testDebugUnitTest');
    const row = { module: module.module, tests: 0, failures: 0, errors: 0, skipped: 0 };
    for (const name of fs.readdirSync(directory).filter(name => /^TEST-.*\.xml$/.test(name))) {
      const text = fs.readFileSync(path.join(directory, name), 'utf8').match(/<testsuite\b[^>]*>/)?.[0];
      assert(text);
      const attrs = Object.fromEntries([...text.matchAll(/(\w+)="([^"]*)"/g)].map(match => [match[1], match[2]]));
      for (const key of Object.keys(total)) { row[key] += Number(attrs[key]); total[key] += Number(attrs[key]); }
    }
    assert.equal(row.tests, module.tests);
    exportedModules.push(row);
  }
  assert.deepEqual(total, summary.totals);
  const logBytes = fs.readFileSync(path.join(temporary, 'github-source-tests.log'));
  const log = logBytes.subarray(0, 2).equals(Buffer.from([0xFF, 0xFE])) ?
    logBytes.toString('utf16le') : logBytes.toString('utf8');
  assert(log.includes('BUILD SUCCESSFUL') && !log.includes('BUILD FAILED'));
  const exportTests = {
    scope: 'Sanitized public repository source, full eight-module rerun; not real-device visual acceptance',
    totals: total, modules: exportedModules, result: log.match(/BUILD SUCCESSFUL[^\r\n]*/)?.[0],
    tasks: log.match(/\d+ actionable tasks:[^\r\n]*/)?.[0], exitCode: 0,
  };
  const exportSummary = `verification/${stage}-export-tests.json`;
  writeJson(path.join(repositoryDirectory, exportSummary), exportTests);
  const codePaths = [...prep.allowed, exportSummary].sort();
  run(git, ['add', '--', ...codePaths]);
  const staged = run(git, ['diff', '--cached', '--name-only', '-z']).split('\0').filter(Boolean).sort();
  assert.deepEqual(staged, codePaths);
  run(git, ['commit', '-m', statusLanes ? 'feat(ui): 三行手机状态与大转向样式车道' :
    'feat(ui): 手机状态移入导航卡并上移音乐卡']);
  const sourceCommit = g(['rev-parse', 'HEAD']);
  const releaseNotes = `releases/${tag}.md`;
  const releaseRecord = `releases/${tag}.json`;
  fs.writeFileSync(path.join(repositoryDirectory, releaseNotes), notes, { flag: 'wx' });
  const safeRecord = { file: release.file, sha256: release.sha256, bytes: release.bytes,
    product: release.product, package: release.package, versionName: release.versionName, versionCode: release.versionCode,
    certificateSHA256: release.certificateSHA256, signatureSDK28: true, zipalign: true,
    tests: summary.totals, exportedSourceTests: exportTests, sourceCommit, tag,
    releaseBuild: release.releaseLog.result, releaseTasks: release.releaseLog.tasks,
    warning, vehicleStatusHandshakeFixIncluded: false, shieldProtected: false,
    installed: false, visualAndVehicleAcceptance: false,
  };
  writeJson(path.join(repositoryDirectory, releaseRecord), safeRecord);
  run(git, ['add', '--', releaseNotes, releaseRecord]);
  run(git, ['commit', '-m', `chore(release): 出包1.4.2 (375) ${release.file.match(/-(\d{12})\.apk$/)[1]}`]);
  const commit = g(['rev-parse', 'HEAD']);
  run(git, ['tag', '-a', tag, '-m', tag]);
  const auth = ['-c', 'credential.helper=', '-c', `credential.helper=!"${gh}" auth git-credential`];
  run(git, [...auth, 'push', 'origin', 'main']);
  run(git, [...auth, 'push', 'origin', `refs/tags/${tag}`]);
  const assets = path.join(temporary, 'github-assets');
  fs.mkdirSync(assets);
  const apk = path.join(assets, release.file), sums = path.join(assets, 'SHA256SUMS.txt');
  const noteFile = path.join(assets, 'RELEASE-NOTES.md');
  fs.copyFileSync(release.destination, apk, fs.constants.COPYFILE_EXCL);
  fs.writeFileSync(sums, `${release.sha256}  ${release.file}\n`, { flag: 'wx' });
  fs.writeFileSync(noteFile, notes, { flag: 'wx' });
  run(gh, ['release', 'create', tag, '--repo', fullName, '--verify-tag',
    '--title', `Apple CarPlay 1.4.2 (375) ${statusLanes ? '三行状态与实心车道' : '导航双卡'} ${release.file.match(/-(\d{12})\.apk$/)[1]}`,
    '--notes-file', noteFile, '--latest', apk, sums, noteFile]);
  checkRemote();
  assert.equal(api(`repos/${fullName}/commits/main`).sha, commit);
  const remote = api(`repos/${fullName}/releases/tags/${tag}`);
  const asset = remote.assets.find(asset => asset.name === release.file);
  assert(asset && asset.state === 'uploaded');
  assert.equal(asset.size, release.bytes);
  assert.equal(asset.digest.toLowerCase(), `sha256:${release.sha256.toLowerCase()}`);
  assert.equal(g(['status', '--porcelain']), '');
  const result = { repository: fullName, visibility: 'public', sourceCommit, commit, tag,
    releaseURL: remote.html_url, file: release.file, sha256: release.sha256,
    assetDigest: asset.digest, sourceDeltaPaths: codePaths, exportTests,
    originalApkAfterUploadSHA256: sha(release.destination), hudRepositoryUnchanged: true,
    knownVehicleReadIssueNotFixed: warning };
  writeJson(path.join(__dirname, `${stage}-github-20261121.json`), result);
  console.log(JSON.stringify(result, null, 2));
} else throw Error('Use prepare, run exported-source tests, then publish.');
