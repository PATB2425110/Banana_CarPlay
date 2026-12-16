#!/usr/bin/env python3
"""按 VIN 取调试隧道身份 token（PC 侧用，不碰车机）。

用法：
  python3 scripts/jumphost/tunnel_token_cli.py --vin L6T7824Z2PZ398296
  python3 scripts/jumphost/tunnel_token_cli.py --vin 398296          # 只给后 6 位也行
  python3 scripts/jumphost/tunnel_token_cli.py --vin ... --license-code DBP-XXXX-XXXX-XXXX

两种鉴权（与授权中心一致）：
  * 不带 --license-code：用管理员令牌（默认读 workspace/agent-hub/credentials/tunnel_admin_token）
  * 带 --license-code：用该车授权码，服务端会校验码 ↔ VIN 绑定
拿到的 token 粘到车机开发者页「隧道 token」那一栏即可（字段 debugTunnelToken）。
"""
import argparse
import json
import os
import sys
import urllib.error
import urllib.request

DEFAULT_URL = "https://p.sosun.cc/api/license/tunnel-token"
DEFAULT_ADMIN_TOKEN_FILE = (
    "/vol1/@appdata/trim.hermes/workspace/agent-hub/credentials/tunnel_admin_token"
)


def resolve_vin(raw):
    vin = raw.strip().upper()
    if len(vin) == 17:
        return vin
    # 只给片段时，从授权中心/状态文件都拿不到完整 VIN —— 明确报错，别瞎补
    sys.exit(f"需要完整 17 位 VIN（收到 {len(vin)} 位：{raw}）")


def main():
    ap = argparse.ArgumentParser(description="按 VIN 取隧道身份 token")
    ap.add_argument("--vin", required=True, help="完整 17 位 VIN")
    ap.add_argument("--license-code", help="该车授权码（不填则用管理员令牌）")
    ap.add_argument("--url", default=DEFAULT_URL)
    ap.add_argument("--admin-token-file", default=DEFAULT_ADMIN_TOKEN_FILE)
    ap.add_argument("--json", action="store_true", help="输出原始 JSON")
    args = ap.parse_args()

    vin = resolve_vin(args.vin)
    payload = {"productId": "dbplay", "vin": vin}
    headers = {"Content-Type": "application/json"}
    if args.license_code:
        payload["licenseCode"] = args.license_code.strip()
    else:
        try:
            with open(args.admin_token_file, encoding="utf-8") as handle:
                token = handle.read().strip()
        except FileNotFoundError:
            sys.exit(f"缺管理员令牌文件：{args.admin_token_file}")
        if not token:
            sys.exit("管理员令牌文件为空")
        headers["X-Tunnel-Admin"] = token

    request = urllib.request.Request(
        args.url, data=json.dumps(payload).encode("utf-8"), headers=headers, method="POST"
    )
    try:
        with urllib.request.urlopen(request, timeout=20) as resp:
            body = json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as error:
        detail = error.read().decode("utf-8", "replace")
        sys.exit(f"HTTP {error.code}：{detail}")
    except Exception as error:  # noqa: BLE001
        sys.exit(f"请求失败：{error}")

    if args.json:
        print(json.dumps(body, ensure_ascii=False))
        return
    if not body.get("success"):
        sys.exit("签发失败：%s（%s）" % (body.get("message"), body.get("code")))
    print(f"VIN    : {body.get('vin')}")
    print(f"鉴权   : {body.get('auth')}")
    print(f"token  : {body.get('token')}")
    print("用法   : 粘到该车开发者页「隧道 token」栏 → 拨开关即按 token 占槽")


if __name__ == "__main__":
    main()
