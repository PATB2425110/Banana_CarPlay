#!/bin/bash
# ---------------------------------------------------------------------------
# 把「工作区里的本地 AI 记忆」同步进仓库的 agent-memory/ 快照目录。
#
# 为什么要脚本：记忆的**唯一读写位置在仓库之外**，而且有**两处**来源。
# 手敲 cp 时极易只同步其中一处，造成"仓库里少一半记忆"这种无声缺口。
#
#   来源 1（现行）  ../.workbuddy-ai/memory/          →  agent-memory/*.md
#   来源 2（早期）  ../.ai/                          →  agent-memory/{legacy,context,reverse-engineering}/
#
# 来源 2 原本靠仓库里的 `agent_docs` junction 暴露，但那个路径被上游
# `.gitignore` 的 `agent_docs/` 规则忽略 ⇒ **内容从来没进过 git**。
# 本脚本把它复制成真实目录，才能真正版本化。
#
# 用法（在仓库根 xcertplay/ 下，或用绝对路径调用都行）：
#     bash scripts/sync-agent-memory.sh
#
# 同步完不会自动提交，自己 git add / commit。
# ---------------------------------------------------------------------------
set -u

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
WORKSPACE_ROOT="$(cd "$REPO_ROOT/.." && pwd)"

CANON_MEM="$WORKSPACE_ROOT/.workbuddy-ai/memory"
CANON_AI="$WORKSPACE_ROOT/.ai"
DEST="$REPO_ROOT/agent-memory"

copied=0

# ---------------------------------------------------------------- 来源 1
if [ -d "$CANON_MEM" ]; then
    mkdir -p "$DEST"
    cp -f "$CANON_MEM"/*.md "$DEST"/
    n=$(ls "$CANON_MEM"/*.md 2>/dev/null | wc -l)
    copied=$((copied + n))
    echo "[1/3] $CANON_MEM  ->  agent-memory/            ($n 个文件)"
else
    echo "[1/3] 跳过：找不到 $CANON_MEM"
fi

# ---------------------------------------------------------------- 来源 2
# 反编译台账：留在 .ai/ 根下的 *.md（README.md 除外，其内容已并入 agent-memory/README.md）
RE_LEDGERS=(
    "GEELY-CLUSTER-REVERSE.md"
    "GEELY-ARROWS-EXTRACT.md"
    "HUD-BRIDGE-REVERSE.md"
    "SELFDRAW-REVERSE.md"
)

if [ -d "$CANON_AI" ]; then
    # 2a 早期记忆条目（一文件一主题 + INDEX.md）
    if [ -d "$CANON_AI/memory" ]; then
        mkdir -p "$DEST/legacy"
        cp -f "$CANON_AI/memory"/*.md "$DEST/legacy"/
        n=$(ls "$CANON_AI/memory"/*.md 2>/dev/null | wc -l)
        copied=$((copied + n))
        echo "[2/3] $CANON_AI/memory  ->  agent-memory/legacy/       ($n 个文件)"
    fi

    # 2b 项目上下文
    if [ -d "$CANON_AI/context" ]; then
        mkdir -p "$DEST/context"
        cp -f "$CANON_AI/context"/*.md "$DEST/context"/
        n=$(ls "$CANON_AI/context"/*.md 2>/dev/null | wc -l)
        copied=$((copied + n))
        echo "      $CANON_AI/context  ->  agent-memory/context/      ($n 个文件)"
    fi

    # 2c 反编译台账（逐个判断，缺了要说出来，不能静默少同步）
    mkdir -p "$DEST/reverse-engineering"
    for f in "${RE_LEDGERS[@]}"; do
        if [ -f "$CANON_AI/$f" ]; then
            cp -f "$CANON_AI/$f" "$DEST/reverse-engineering/"
            copied=$((copied + 1))
            echo "      $CANON_AI/$f  ->  agent-memory/reverse-engineering/"
        else
            echo "      ⚠️ 缺文件（未同步）：$CANON_AI/$f"
        fi
    done
else
    echo "[2/3] 跳过：找不到 $CANON_AI"
fi

# ---------------------------------------------------------------- 复核
echo "[3/3] 同步完成，共 $copied 个文件。"
cd "$REPO_ROOT" || exit 1
changed=$(git status --porcelain -- agent-memory | wc -l)
if [ "$changed" -eq 0 ]; then
    echo "      agent-memory/ 与 HEAD 一致（无改动）。"
else
    echo "      agent-memory/ 有 $changed 处改动："
    git status --porcelain -- agent-memory
fi
