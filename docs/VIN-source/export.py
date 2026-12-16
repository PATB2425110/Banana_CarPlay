#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""把 VIN 链路的真实源文件按原路径结构导出到本目录（幂等，可反复运行）。

本目录可能被拷到任意位置（例如 `C:/Users/<你>/Desktop/Vin`），所以**工程根不再
写死**，按以下优先级解析：

    1. 命令行 `--root <xcertplay 工程根>`
    2. 环境变量 `DBPLAY_ROOT`
    3. 按"本目录上两级"推断（原位置 `xcertplay/docs/VIN-source/` 正好命中）

用法：
    python export.py --root C:/Users/Santali/Desktop/CarPlay/xcertplay
    python export.py                       # 在 docs/VIN-source/ 原位时可直接跑

行为：
  1. 复制 CORE / CONSUMERS 两组文件到 core/ 与 consumers/；
  2. 生成 MANIFEST.sha256（相对路径 + SHA-256），用于核对快照是否与真源一致。

⚠️ 本目录是**只读快照**，唯一真源是 `car/`。改代码请改真源，然后重跑本脚本。
"""

from __future__ import annotations

import argparse
import hashlib
import os
import shutil
import sys
from pathlib import Path

OUT = Path(__file__).resolve().parent

# 原位置（xcertplay/docs/VIN-source）的上两级正好是 xcertplay。
DEFAULT_ROOT = Path(__file__).resolve().parents[2]

CORE = [
    "car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/CarVinReader.kt",
    "car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/VinShellFallback.kt",
    "car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/CarShell.kt",
    "car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/CarDeviceInfo.kt",
    "car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/CarDeveloperPrefs.kt",
    "car/core-bridge/src/main/java/ecarx/car/IECarXCar.java",
    "car/core-bridge/src/main/java/ecarx/car/hardware/property/ECarXCarPropertyManagerBase.java",
    "car/core-bridge/src/main/java/ecarx/car/hardware/vehicle/ECarXCarVinManager.java",
    "car/core-bridge/src/main/java/ecarx/car/hardware/vehicle/PATypes.java",
    "car/core-bridge/src/test/java/com/dbtool/carplay/bridge/developer/CarVinReaderTest.kt",
]

CONSUMERS = [
    "car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/CarVehicleProfileReporter.kt",
    "car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/CarDeviceStatusSync.kt",
    "car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/CarMfiBlockStore.kt",
    "car/core-bridge/src/main/java/com/dbtool/carplay/bridge/theme/ThemeAccount.kt",
    "car/core-bridge/src/main/java/com/dbtool/carplay/bridge/theme/ThemeAuthorizationClient.kt",
    "car/api/src/main/java/com/dbtool/carplay/api/developer/CarDeveloperContract.kt",
]


def resolve_root() -> Path:
    parser = argparse.ArgumentParser(
        description="导出 DBPlay VIN 源码快照",
        epilog="工程根 = 含 car/ 的那一级目录（例如 .../CarPlay/xcertplay）",
    )
    parser.add_argument("--root", help="xcertplay 工程根（含 car/ 的目录）")
    args = parser.parse_args()

    if args.root:
        return Path(args.root).expanduser().resolve()
    env = os.environ.get("DBPLAY_ROOT")
    if env:
        return Path(env).expanduser().resolve()
    return DEFAULT_ROOT


def export(root: Path, files: list[str], group: str) -> list[tuple[str, str]]:
    rows: list[tuple[str, str]] = []
    for rel in files:
        src = root / rel
        if not src.is_file():
            print(f"  ✗ 缺失：{rel}", file=sys.stderr)
            continue
        dst = OUT / group / rel
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(src, dst)
        digest = hashlib.sha256(src.read_bytes()).hexdigest()
        rows.append((f"{group}/{rel}", digest))
        print(f"  ✓ {group}/{rel}")
    return rows


def main() -> int:
    root = resolve_root()
    if not (root / "car").is_dir():
        print(f"✗ 工程根不对：{root}", file=sys.stderr)
        print(
            "  请显式指定：python export.py --root <xcertplay 工程根>\n"
            "  或设置环境变量：DBPLAY_ROOT=<xcertplay 工程根>",
            file=sys.stderr,
        )
        return 1

    print(f"工程根：{root}")
    print(f"输出：  {OUT}\n")
    rows = export(root, CORE, "core") + export(root, CONSUMERS, "consumers")
    manifest = OUT / "MANIFEST.sha256"
    manifest.write_text(
        "".join(f"{digest}  {path}\n" for path, digest in rows),
        encoding="utf-8",
        newline="\n",  # ⚠️ 必须显式 LF：Windows 默认会把 \n 写成 \r\n，
                       #    导致 sha256sum -c 把文件名末尾的 \r 当成路径的一部分
    )
    print(f"\n共 {len(rows)} 个文件，清单写入 {manifest.name}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
