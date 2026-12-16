// Prepare isolated upload snapshots only. Does not change product trees, sign, install, or publish.
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const assert = require('assert/strict');
const source = path.resolve(__dirname, '../..');
const hudSource = 'C:/Users/17900/dbplay-build/Jiaozi-HudBridge-NavRecovery-20261120';
const output = 'C:/Users/17900/AppData/Local/Temp/opencode/banana-github-upload-20261121';
assert(!fs.existsSync(output), 'Refuse to overwrite a prepared snapshot');
fs.mkdirSync(output);
const hash = bytes => crypto.createHash('sha256').update(bytes).digest('hex').toUpperCase();
const sha = file => hash(fs.readFileSync(file));
const textExtension = /\.(kt|kts|java|xml|gradle|properties|toml|c|cpp|h|hpp|cmake|ps1|sh|py|cjs|js|json|md|yml|yaml|txt|smali|pro|bat|aidl)$/i;
const skipDirs = new Set(['build', '.gradle', '.kotlin', '.cxx', '.externalNativeBuild', '.git',
  '.idea', '.vscode', '__pycache__', 'keystore', 'signing', 'offline-mfi']);
const skipName = /^(?:local\.properties|keystore\.properties|\.env(?:\..*)?|password\.dpapi)$|\.(?:pk8|p12|pfx|jks|keystore|pem|key|dpapi|log|pyc|apk|idsig)$/i;
const vins = new Map();
function sanitize(text, relative, records) {
  let result = text.replace(/\bL6T[A-HJ-NPR-Z0-9]{14}\b/g, value => {
    if (!vins.has(value)) vins.set(value, `L6TTEST${String(vins.size + 1).padStart(10, '1')}`);
    return vins.get(value);
  });
  for (const [original, synthetic] of vins) {
    result = result.replaceAll(`${original.slice(0, 3)}***${original.slice(-6)}`,
      `${synthetic.slice(0, 3)}***${synthetic.slice(-6)}`);
  }
  // Source comments/test fixtures and documents only: no real vehicle identities in upload.
  // Preserve app/build code except the explicitly recorded VIN fixture/comment substitutions.
  if (result !== text) records.push({ path: relative, kind: 'vehicle-identifier-replaced-with-synthetic-fixture' });
  return result;
}
function snapshot(name, from) {
  const target = path.join(output, name);
  fs.mkdirSync(target);
  const rows = [], transformations = [], omitted = [];
  function copy(relative, destination = relative) {
    const input = path.join(from, relative);
    const info = fs.lstatSync(input);
    if (info.isSymbolicLink()) { omitted.push({ path: relative, reason: 'symlink-not-followed' }); return; }
    if (info.isDirectory()) {
      if (skipDirs.has(path.basename(relative))) {
        omitted.push({ path: relative.replaceAll('\\', '/'), reason: 'local-build-cache-or-identity-directory' });
        return;
      }
      for (const entry of fs.readdirSync(input)) copy(path.join(relative, entry), path.join(destination, entry));
      return;
    }
    if (!info.isFile()) return;
    const normalized = relative.replaceAll('\\', '/');
    if (skipName.test(path.basename(relative))) {
      omitted.push({ path: normalized, reason: 'private-local-file-or-generated-artifact' });
      return;
    }
    const original = fs.readFileSync(input);
    let bytes = original;
    if (textExtension.test(relative) || /(?:^|\/)(?:LICENSE|gradlew)$/.test(normalized)) {
      bytes = Buffer.from(sanitize(original.toString('utf8'), normalized, transformations));
    }
    const file = path.join(target, destination);
    fs.mkdirSync(path.dirname(file), { recursive: true });
    fs.writeFileSync(file, bytes, { flag: 'wx' });
    rows.push({ path: destination.replaceAll('\\', '/'), bytes: bytes.length, sourceSHA256: hash(original),
      sha256: hash(bytes), unchangedBytes: bytes.equals(original) });
  }
  return { name, from, target, rows, transformations, omitted, copy };
}
const car = snapshot('Banana_CarPlay', source);
for (const dir of ['car', 'shared', 'common', 'mobile', 'automotive', 'gradle', 'configs', 'asset']) car.copy(dir);
for (const file of ['.gitattributes', '.gitignore', 'build.gradle.kts', 'settings.gradle.kts', 'gradle.properties',
  'gradlew', 'gradlew.bat', 'LICENSE', 'ARCHITECTURE.md', 'UPSTREAM.md', 'PATCHES.md']) car.copy(file);
car.copy('README.md', 'README.upstream.md');
car.copy('README.zh-CN.md', 'README.upstream.zh-CN.md');
for (const file of ['footprint.ps1', 'install-mfi-identity.ps1', 'sync-upstream.ps1', 'test-media-stability.ps1']) {
  car.copy(`scripts/${file}`);
}
for (const file of ['APPLE-CARPLAY-PRODUCT-20261116.md', 'APPLE-CARPLAY-CHANGES-AND-PITFALLS-20261119.md',
  'OSN2-VEHICLE-API-REFERENCE-20261120.md']) car.copy(`docs/${file}`);
car.copy('verification/apple-product/vehicle-read-safety-release-20261121.md', 'docs/VEHICLE-READ-SAFETY-RELEASE.md');
car.copy('verification/apple-product/vehicle-read-safety-switch-20261121.md', 'docs/VEHICLE-READ-SAFETY.md');
car.copy('verification/apple-product/vehicle-read-safety-release-test-summary-20261121.json', 'verification/local-test-summary.json');
const hud = snapshot('Bbanana_HudBridge', hudSource);
for (const name of ['src', 'smali', 'res', 'compile-stubs', 'tests', 'tools', '.gitignore',
  'AndroidManifest.xml', 'build.ps1', 'RELEASE-0.12.md', 'RELEASE-0.13.md']) hud.copy(name);
function add(project, relative, content) {
  const file = path.join(project.target, relative);
  fs.mkdirSync(path.dirname(file), { recursive: true });
  fs.writeFileSync(file, content, { flag: 'wx' });
}
const carRelease = JSON.parse(fs.readFileSync(path.join(source,
  'verification/apple-product/vehicle-read-safety-release-delivery-20261121.json'), 'utf8'));
const carApk = carRelease.destination;
const hudApk = path.join(hudSource, 'release/Jiaozi-HudBridge-0.13-13-nav-recovery-release.apk');
assert.equal(sha(carApk), '42775B7FBF1664BDED474D4E532141F038957AEE9D67886E4E1FE2D43045C314');
assert.equal(sha(hudApk), '8B3AEF812B5A767243A7750AE86B9FB8A5D57E17DB942B4A6F0EC50FA1505511');
add(car, 'README.md', `# Banana_CarPlay

私有维护仓库：当前Apple CarPlay独立工程源码快照。仓库名称不改变应用产品名、包名或签名。

## 当前交付

- Apple CarPlay／\`io.dushu.car\`／1.4.2(code375)，原证书签名、未加固。
- APK：\`${path.basename(carApk)}\`（见本仓库Releases）。
- SHA256：\`${sha(carApk)}\`。
- 最新本地8模块JUnit：2468项，0失败／错误／跳过；详见\`verification/local-test-summary.json\`。
- 燃油车Vehicle Status A100/A101/A102、独立通道lease、严格原车权限／有效性检查。
- “读取车辆状态”默认关闭；设置→车机→车辆状态读取，手动确认后重连才启用。
- 活跃读取未正常退出时下次启动保护性关闭，系统杀进程／断电也可能触发。不保证SDK不崩溃，不是实车验收。

## 构建与签名

现有工程使用Android Studio JBR、SDK37及NDK（见Gradle配置）。在\`local.properties\`自行配置SDK路径。

\`\`\`powershell
.\\gradlew.bat :shared:testDebugUnitTest :car:api:testDebugUnitTest :car:core-bridge:testDebugUnitTest :car:platform-android:testDebugUnitTest :car:platform-ecarx:testDebugUnitTest :car:platform-geely:testDebugUnitTest :car:ui:testDebugUnitTest :car:app:testDebugUnitTest -PallowRelease=false --no-configuration-cache
.\\gradlew.bat :car:app:assembleRelease -PallowRelease=true -Pdbplay.signingDir=<本机受保护的签名目录> --no-configuration-cache
\`\`\`

APK签名私钥／口令不入库；缺原证书无法制作同证书覆盖包。版本在本独立分支固定为1.4.2/code375，不自动递增。

原始APK中内置MFi身份已由仓库所有者明确确认为公开测试身份，并授权把原APK上传私有Release。源码快照不提交单独身份文件；按\`scripts/install-mfi-identity.ps1\`或运行时导入你合法持有的身份。不得将未知来源私钥／签名材料提交入库。

OEM框架JAR仅为此私有项目的compileOnly编译依赖，来自用户提供的目标ROM；不随产品APK分发，不代表其有公开再分发许可。GPL声明不覆盖厂商闭源资料。

## 上传快照边界

- 完整保留car/shared/common/mobile/automotive源码、资源、测试、Gradle wrapper及所列编译依赖。
- 不上传构建缓存、私钥／密码、私人设备日志、agent记忆、跳板服务器脚本或自动CI发布配置。
- 源码注释／测试及文档中的现场VIN已在本上传副本替换为稳定合成fixture；本地原工程／APK不修改。逐文件差异见\`SOURCE-SNAPSHOT.json\`。
- 历史构建记录属于原开发机；不把源码导出后的验证或GitHub上传当成新一轮实车验收。

## 来源与许可

基于DBPlay独立分支及GPL-3.0上游[shilapi/xcertplay](https://github.com/shilapi/xcertplay)，保留原作者徐大兵及原文件版权／来源说明。
许可证见\`LICENSE\`，架构／继承见\`ARCHITECTURE.md\`、\`UPSTREAM.md\`；上游README保留为\`README.upstream*.md\`。
`);
add(hud, 'README.md', `# Bbanana_HudBridge

私有维护仓库：当前已交付饺子踏板0.13/code13源码快照，与Banana_CarPlay配套。
仓库名称不更改原应用身份：\`com.baidu.naviauto\`，保留Stewie Binder接口及原签名证书。

## 当前版本

- 0.13/code13，修复再次导航的启动状态恢复／旧成功收据残留，保留首tick不抢跑边界。
- 最新已交付APK见Releases，SHA256：\`${sha(hudApk)}\`。
- 既有本地验证：10组host测试679断言、56范围检查、DEX签名／引用检查通过；无安装／实车验收。
- 原包签名v1/v2/v3及zipalign已核验，未加固。

## 结构与构建

- \`smali/\`：用户提供的原始实现及既有适配，不是宣称重新取得完整未混淆源码。
- \`src/\`：维护的Java辅助实现；\`compile-stubs/\`仅编译签名。
- \`res/\`、\`AndroidManifest.xml\`：资源及应用声明。
- \`tests/\`：本地host模型、静态协议和范围检查；后者部分依赖开发机历史基线，不将其称为可独立实车测试。
- \`tools/lib/\`：既有构建依赖及来源摘要。

\`build.ps1\`／\`tests/run-host.ps1\`保留原开发机Windows工具路径。迁移机器时配置Android Studio JBR、SDK／D8／AAPT2和脚本依赖路径后运行；不保证未经配置直接构建。

\`\`\`powershell
.\\tests\\run-host.ps1
.\\build.ps1
\`\`\`

签名目录不入库；\`-Sign\`要求自己受保护的原签名证书及环境变量，不生成新证书冒充可覆盖安装。不要提交p12／DPAPI密码文件或生产日志。

来源为用户提供0.12工程的独立0.13维护副本。原smali／第三方资料不因上传私有仓库而获得额外公开许可；未虚构统一开源许可证，保留原始来源／版权声明。
`);
const extraIgnore = `
# Private upload snapshot safety
**/offline-mfi/
**/keystore/
**/signing/
*.jks
*.keystore
*.p12
*.pfx
*.pk8
*.pem
*.key
*.dpapi
keystore.properties
local.properties
.env
.env.*
**/build/
**/.gradle/
**/.kotlin/
*.apk
*.idsig
*.log
`;
for (const project of [car, hud]) {
  fs.appendFileSync(path.join(project.target, '.gitignore'), extraIgnore);
  add(project, 'SOURCE-SNAPSHOT.json', JSON.stringify({
    kind: 'Initial private source snapshot, not imported original git history',
    upstreamAndCopyrightNotRemoved: true,
    files: project.rows, transformations: project.transformations,
    excluded: project.omitted,
    extraExcludedScope: project === car ?
      ['private device logs', 'agent memory', 'jump-host service scripts', 'local SDK/signing paths', '.github automation'] :
      ['build outputs', 'release binaries in git', 'signing materials'],
  }, null, 2));
}
const findings = [];
for (const project of [car, hud]) {
  function scan(directory) {
    for (const entry of fs.readdirSync(directory, { withFileTypes: true })) {
      const file = path.join(directory, entry.name);
      if (entry.isDirectory()) { scan(file); continue; }
      assert(!skipName.test(entry.name), `Excluded name survived: ${file}`);
      if (!textExtension.test(file) && entry.name !== 'gradlew' && entry.name !== 'LICENSE') continue;
      const text = fs.readFileSync(file, 'utf8');
      const patterns = [
        ['credential-token', /\b(?:gh[pousr]_[A-Za-z0-9_]{20,}|github_pat_[A-Za-z0-9_]{20,}|AKIA[A-Z0-9]{16})\b/],
        ['embedded-private-key', /-----BEGIN (?:RSA |EC |OPENSSH |ENCRYPTED )?PRIVATE KEY-----\s+[A-Za-z0-9+/=]{32,}/],
        ['credentialed-url', /https?:\/\/[^\s/"'<>]+:[^\s/@"'<>]+@/],
      ];
      for (const [kind, regex] of patterns) if (regex.test(text)) findings.push({
        project: project.name, path: path.relative(project.target, file).replaceAll('\\', '/'), kind,
      });
    }
  }
  scan(project.target);
}
assert.equal(findings.length, 0, `Secret scan findings (paths only): ${JSON.stringify(findings)}`);
const result = {
  owner: 'PATB2425110', private: true, upload: 'Source plus latest original APKs in private releases',
  publicTestMfiIdentityInCarApkExplicitlyAuthorizedByOwner: true,
  snapshots: [car, hud].map(project => ({
    name: project.name, path: project.target, copiedFiles: project.rows.length,
    transformations: project.transformations.length, omitted: project.omitted.length,
  })),
  releases: [
    { repository: car.name, source: carApk, filename: path.basename(carApk),
      tag: 'v1.4.2-375-202611210125', sha256: sha(carApk) },
    { repository: hud.name, source: hudApk, filename: 'Jiaozi-HudBridge-0.13-13-20261120213344.apk',
      tag: 'v0.13-13', sha256: sha(hudApk) },
  ],
  strongSecretPatternFindings: findings,
};
fs.writeFileSync(path.join(output, 'upload-plan.json'), JSON.stringify(result, null, 2), { flag: 'wx' });
console.log(JSON.stringify(result, null, 2));
