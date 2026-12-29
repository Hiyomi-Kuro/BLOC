#!/usr/bin/env bash
# 将上游 10miaomiao/bilimiao2 的最新源码同步到 BLOC，并重新应用完整的 BLOC 定制补丁。
# 要求工作区干净；同步前先备份，补丁冲突或应用失败时会自动回滚，当前项目文件保持不变。
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
UPSTREAM_DIR="$ROOT_DIR/.tmp/bilimiao2"
UPSTREAM_URL="https://github.com/10miaomiao/bilimiao2.git"
UPSTREAM_BRANCH="master"
PATCH_FILE="$ROOT_DIR/patches/bloc.patch"
WORK_DIR="$ROOT_DIR/.tmp/upstream-sync"
BACKUP_DIR="$ROOT_DIR/.tmp/sync-backups/backup-$(date +%Y%m%d-%H%M%S)"

fail() {
  echo "错误：$*" >&2
  exit 1
}

if ! git -C "$ROOT_DIR" rev-parse --is-inside-work-tree >/dev/null 2>&1; then
  fail "$ROOT_DIR 不是 Git 工作区"
fi

for marker in MERGE_HEAD REBASE_HEAD CHERRY_PICK_HEAD REVERT_HEAD; do
  if git -C "$ROOT_DIR" rev-parse -q --verify "$marker" >/dev/null 2>&1; then
    fail "检测到未完成的 Git 操作（$marker），请先处理后再同步"
  fi
done

if [ -n "$(git -C "$ROOT_DIR" status --porcelain --untracked-files=normal)" ]; then
  echo "错误：BLOC 工作区存在未提交或未跟踪的改动，请先提交或暂存后再同步。" >&2
  git -C "$ROOT_DIR" status --short >&2
  exit 1
fi

if [ ! -s "$PATCH_FILE" ]; then
  fail "找不到或补丁文件为空：$PATCH_FILE"
fi

# 防止使用不含 BLOC 核心定制（AI 功能、固定签名等）的不完整补丁覆盖项目。
for required in \
  "bilimiao-comm/src/commonMain/kotlin/com/a10miaomiao/bilimiao/comm/ai/" \
  "bilimiao-compose/src/commonMain/kotlin/cn/a10miaomiao/bilimiao/compose/pages/ai/" \
  "bilimiao-compose/src/commonMain/kotlin/cn/a10miaomiao/bilimiao/compose/pages/knowledge/" \
  "docs/AI_FEATURES.md" \
  "keystore/bloc-debug.jks"; do
  if ! grep -q "diff --git a/$required" "$PATCH_FILE"; then
    fail "BLOC 补丁缺少必要定制内容：$required"
  fi
done

if grep -q '^diff --git a/patches/bloc.patch ' "$PATCH_FILE"; then
  fail "BLOC 补丁不应包含 patches/bloc.patch 自身，请重新生成完整补丁"
fi

PRE_SYNC_COMMIT="$(git -C "$ROOT_DIR" rev-parse --short HEAD 2>/dev/null || echo unknown)"

if [ ! -d "$UPSTREAM_DIR/.git" ]; then
  mkdir -p "$(dirname "$UPSTREAM_DIR")"
  git clone --depth 1 --branch "$UPSTREAM_BRANCH" "$UPSTREAM_URL" "$UPSTREAM_DIR"
fi

# 始终获取上游 master 的最新提交，记录准确的 commit SHA。
git -C "$UPSTREAM_DIR" fetch --depth 1 origin "$UPSTREAM_BRANCH"
TARGET_SHA="$(git -C "$UPSTREAM_DIR" rev-parse --verify 'FETCH_HEAD^{commit}')"
if ! git -C "$UPSTREAM_DIR" cat-file -e "${TARGET_SHA}^{commit}" 2>/dev/null; then
  fail "无法验证上游提交对象：$TARGET_SHA"
fi
echo "BLOC 同步前提交: $PRE_SYNC_COMMIT"
echo "上游目标提交: $TARGET_SHA"

rm -rf "$WORK_DIR"
mkdir -p "$WORK_DIR"
git -C "$UPSTREAM_DIR" archive "$TARGET_SHA" | tar -x -C "$WORK_DIR"

git -C "$WORK_DIR" init -q

# 先在临时工作区做完整补丁预检，冲突时不触碰当前项目文件。
if ! git -C "$WORK_DIR" apply --check --binary --whitespace=nowarn "$PATCH_FILE"; then
  rm -rf "$WORK_DIR"
  echo "错误：BLOC 定制补丁无法直接应用到上游 $TARGET_SHA（补丁冲突）。" >&2
  echo "冲突处理：未修改当前项目文件；请先根据冲突更新 patches/bloc.patch 后重试。" >&2
  exit 1
fi
if ! git -C "$WORK_DIR" apply --binary --whitespace=nowarn "$PATCH_FILE"; then
  rm -rf "$WORK_DIR"
  echo "错误：应用 BLOC 定制补丁失败。" >&2
  echo "冲突处理：未修改当前项目文件。" >&2
  exit 1
fi
rm -rf "$WORK_DIR/.git"

# 补丁文件本身不包含在补丁里，应用补丁后单独放回工作目录。
mkdir -p "$WORK_DIR/patches"
cp "$PATCH_FILE" "$WORK_DIR/patches/bloc.patch"

python3 - "$ROOT_DIR" "$WORK_DIR" "$BACKUP_DIR" "$TARGET_SHA" <<'PY'
import filecmp
import json
import os
import shutil
import subprocess
import sys
from pathlib import Path

root = Path(sys.argv[1]).resolve()
work = Path(sys.argv[2]).resolve()
backup = Path(sys.argv[3]).resolve()
target_sha = sys.argv[4]

ignore = {".git", ".tmp"}

# 只处理 Git 跟踪的文件；未跟踪的独立模块、.tmp、.gradle、build 等本地内容一律保留。
tracked_raw = subprocess.check_output(
    ["git", "-C", str(root), "ls-files", "-z", "--cached"]
)
tracked = sorted(
    rel
    for raw in tracked_raw.split(b"\0")
    if raw
    for rel in (raw.decode(),)
    if not any(part in ignore for part in Path(rel).parts)
)
tracked_set = set(tracked)

work_files = {}
for dirpath, dirnames, filenames in os.walk(work):
    dirnames[:] = [d for d in dirnames if d not in ignore]
    for name in filenames:
        path = Path(dirpath) / name
        rel = str(path.relative_to(work))
        work_files[rel] = path
work_set = set(work_files)

added = sorted(work_set - tracked_set)
deleted = sorted(tracked_set - work_set)
modified = sorted(
    rel
    for rel in tracked_set & work_set
    if not filecmp.cmp(root / rel, work_files[rel], shallow=False)
)

# 同步前备份全部跟踪文件，失败或中断时可恢复。
backup.mkdir(parents=True, exist_ok=True)
(backup / "files").mkdir(parents=True, exist_ok=True)
(backup / "manifest.json").write_text(
    json.dumps(
        {
            "root": str(root),
            "target_upstream_sha": target_sha,
            "tracked_files": tracked,
        },
        ensure_ascii=False,
        indent=2,
    ),
    encoding="utf-8",
)
for rel in tracked:
    src = root / rel
    if src.exists() and src.is_file():
        dst = backup / "files" / rel
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(src, dst)

def rollback():
    for rel in added:
        target = root / rel
        if target.exists() and target.is_file():
            target.unlink()
    for rel in tracked:
        src = backup / "files" / rel
        if src.exists():
            dst = root / rel
            dst.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(src, dst)

try:
    for rel in deleted:
        target = root / rel
        if target.exists():
            target.unlink()
    for rel, src in work_files.items():
        dst = root / rel
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(src, dst)
except Exception:
    rollback()
    raise

total = len(added) + len(modified) + len(deleted)
print(f"同步前备份: {backup}")
print(f"上游 commit: {target_sha}")
print(f"变更文件: 新增 {len(added)}，修改 {len(modified)}，删除 {len(deleted)}，合计 {total}")
print("冲突处理: 无冲突（完整 BLOC 补丁已直接应用到最新上游）")
PY

echo "上游源码已同步并重新应用 BLOC 完整定制补丁。"
echo "请检查 git status / git diff，确认后提交并推送到 main 触发构建。"
