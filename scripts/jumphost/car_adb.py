#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
按 VIN 从跳板 status.json 找端口，并 adb 进指定车机。

用法：
    DBPLAY_JUMP_HOST=user@jump.example SSHPASS=... \
        python3 car_adb.py --vin L6T7824Z2PZ398296
    ... --vin 398296 --dry-run

约束：
- host 只从 DBPLAY_JUMP_HOST 读，口令只从 SSHPASS 读；本文件不落任何凭据。
- 读状态只走 SSH `cat /run/dbplay-tunnel/status.json`，不改跳板任何文件。
- 真实执行时无论成功失败都 `adb kill-server`：跳板上的 adb server 每 0.25s
  自旋敲 15555，会把车机唯一的桥接槽抢走并踢下线。
- `--dry-run` 只打印命令，不启动 adb，也不 kill-server。
"""

import argparse
import json
import os
import re
import subprocess
import sys

DEFAULT_STATUS_PATH = "/run/dbplay-tunnel/status.json"
DEFAULT_KEY = "default"


def mask_vin(vin):
    """与 relay_v8 同一打码口径：保留前 3 后 3。"""
    text = re.sub(r"[^A-Z0-9-]", "", (vin or "").strip().upper())
    if not text:
        return "(空)"
    if len(text) <= 6:
        if len(text) <= 2:
            return "*" * max(1, len(text))
        return text[:1] + "***" + text[-1:]
    return text[:3] + "***" + text[-3:]


def die(message):
    print("ERROR: %s" % message, file=sys.stderr)
    return 1


def read_status(args):
    """本地文件仅用于调试；生产默认走 SSH 只读 cat。"""
    local = args.status_file or os.environ.get("DBPLAY_TUNNEL_STATUS_FILE")
    if local:
        with open(local, "r", encoding="utf-8") as f:
            return json.load(f)

    host = os.environ.get("DBPLAY_JUMP_HOST", "").strip()
    if not host:
        raise RuntimeError("缺少环境变量 DBPLAY_JUMP_HOST")
    if not os.environ.get("SSHPASS"):
        raise RuntimeError("缺少环境变量 SSHPASS")

    cmd = [
        "sshpass", "-e",
        "ssh",
        "-o", "ConnectTimeout=10",
        "-o", "StrictHostKeyChecking=accept-new",
        host,
        "cat", DEFAULT_STATUS_PATH,
    ]
    # SSH 只执行 cat；不改跳板文件，也不在命令行出现口令。
    proc = subprocess.run(cmd, capture_output=True, text=True, timeout=20)
    if proc.returncode != 0:
        raise RuntimeError(
            "读取跳板状态失败（rc=%d）：%s"
            % (proc.returncode, (proc.stderr or "").strip()[:300])
        )
    return json.loads(proc.stdout)


def find_device(status, vin_arg):
    devices = status.get("devices") or {}
    raw = vin_arg.strip().upper()
    if raw in devices:
        return raw, devices[raw]

    # 状态文件只保留打码 VIN（前 3 + *** + 后 6），所以按末尾最多 6 位匹配；
    # 少给几位也能用，多台命中时下面会明确报歧义，不随便挑一台。
    cleaned = re.sub(r"[^A-Z0-9]", "", raw)
    probe = cleaned[-6:] if len(cleaned) >= 6 else cleaned
    def bare(key):
        return key.upper().split("~")[0]

    matches = [
        key for key in devices
        if key != DEFAULT_KEY and probe and bare(key).endswith(probe)
    ]
    if len(matches) == 1:
        return matches[0], devices[matches[0]]
    if len(matches) > 1:
        raise RuntimeError(
            "VIN 片段 %s 匹配到多台：%s"
            % (mask_vin(cleaned), ", ".join(sorted(matches)))
        )

    # 兼容旧 status.json：没有 devices 时，--vin default 仍可走 15555。
    if not devices and raw in ("DEFAULT", ""):
        if status.get("device_online"):
            return DEFAULT_KEY, {
                "port": status.get("adb_port", 15555),
                "online": True,
                "addr": status.get("device_addr"),
                "app_version": "",
            }
    online = [
        key for key, item in devices.items()
        if item.get("online")
    ]
    raise RuntimeError(
        "未找到 VIN %s；当前在线：%s"
        % (mask_vin(cleaned), ", ".join(sorted(online)) or "无")
    )


def kill_adb_server():
    """
    收尾必须 kill-server（跳板 adb server 每 0.25s 自旋敲 15555，
    会把车机唯一桥接槽抢走并踢下线）。
    """
    try:
        subprocess.run(
            ["adb", "kill-server"],
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            timeout=10,
        )
    except Exception as exc:
        print("WARN: adb kill-server 失败：%s" % exc, file=sys.stderr)


def main():
    parser = argparse.ArgumentParser(description="按 VIN 连接 DBPlay 调试隧道")
    parser.add_argument("--vin", required=True, help="完整 VIN 或后 6 位片段")
    parser.add_argument("--dry-run", action="store_true", help="只打印 adb 命令")
    parser.add_argument(
        "--show-auth",
        action=argparse.BooleanOptionalAction,
        default=True,
        help="打印 auth=token/legacy（默认开启）",
    )
    parser.add_argument(
        "--status-file",
        default="",
        help="本地 status.json（调试用；默认经 SSH 读取跳板）",
    )
    args = parser.parse_args()

    rc = 1
    try:
        status = read_status(args)
        key, device = find_device(status, args.vin)
        port = int(device["port"])
        if not device.get("online", True):
            raise RuntimeError("VIN %s 当前不在线" % mask_vin(key))
        cmd = ["adb", "-s", "127.0.0.1:%d" % port, "shell"]
        if args.show_auth:
            print("auth=%s" % device.get("auth", "unknown"))
        print("VIN %s port=%d" % (key, port))
        print(" ".join(cmd))
        if args.dry_run:
            return 0
        rc = subprocess.run(cmd).returncode
    except Exception as exc:
        rc = die(str(exc))
    finally:
        # dry-run 只打印，不启动 adb，也不产生 kill-server 副作用。
        if not args.dry_run:
            kill_adb_server()
    return rc


if __name__ == "__main__":
    raise SystemExit(main())
