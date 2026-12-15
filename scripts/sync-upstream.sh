#!/usr/bin/env bash
# 将上游 10miaomiao/bilimiao2 的最新源码同步到 BLOC，并重新应用 BLOC 定制补丁。
# 补丁冲突时不会修改当前项目文件。
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
UPSTREAM_DIR="$ROOT_DIR/.tmp/bilimiao2"
UPSTREAM_URL="https://github.com/10miaomiao/bilimiao2.git"
UPSTREAM_BRANCH="master"
PATCH_FILE="$ROOT_DIR/patches/bloc.patch"
WORK_DIR="$ROOT_DIR/.tmp/upstream-sync"

if [ ! -f "$PATCH_FILE" ]; then
  echo "错误：找不到补丁文件 $PATCH_FILE" >&2
  exit 1
fi

if [ ! -d "$UPSTREAM_DIR/.git" ]; then
  mkdir -p "$(dirname "$UPSTREAM_DIR")"
  git clone --depth 1 --branch "$UPSTREAM_BRANCH" "$UPSTREAM_URL" "$UPSTREAM_DIR"
fi

git -C "$UPSTREAM_DIR" fetch --depth 1 origin "$UPSTREAM_BRANCH"
TARGET_SHA="$(git -C "$UPSTREAM_DIR" rev-parse FETCH_HEAD)"
echo "上游目标提交: $TARGET_SHA"

rm -rf "$WORK_DIR"
mkdir -p "$WORK_DIR"
git -C "$UPSTREAM_DIR" archive "$TARGET_SHA" | tar -x -C "$WORK_DIR"

git -C "$WORK_DIR" init -q
if ! git -C "$WORK_DIR" apply --binary --whitespace=nowarn "$PATCH_FILE"; then
  echo "错误：BLOC 定制补丁无法直接应用到上游 $TARGET_SHA。" >&2
  echo "请先根据冲突更新 patches/bloc.patch 后重试；当前项目文件未被修改。" >&2
  exit 1
fi
rm -rf "$WORK_DIR/.git"

# 补丁文件本身不包含在补丁里，应用补丁后单独放回工作目录。
mkdir -p "$WORK_DIR/patches"
cp "$PATCH_FILE" "$WORK_DIR/patches/bloc.patch"

python3 - "$WORK_DIR" "$ROOT_DIR" <<'PY'
import os
import shutil
import subprocess
import sys
from pathlib import Path

work = Path(sys.argv[1])
root = Path(sys.argv[2])
ignore = {".git", ".tmp"}

work_files = {}
for dirpath, dirnames, filenames in os.walk(work):
    dirnames[:] = [d for d in dirnames if d not in ignore]
    for name in filenames:
        path = Path(dirpath) / name
        work_files[str(path.relative_to(work))] = path

# 只清理 Git 跟踪或未被忽略的文件，保留 build/、.gradle/ 等本地缓存。
tracked = subprocess.check_output(
    ["git", "-C", str(root), "ls-files", "-z", "--cached", "--others", "--exclude-standard"]
)
root_files = set()
for raw in tracked.split(b"\0"):
    if not raw:
        continue
    rel = raw.decode()
    if not any(part in ignore for part in Path(rel).parts):
        root_files.add(rel)

for rel in sorted(root_files - set(work_files)):
    target = root / rel
    if target.exists():
        target.unlink()

for rel, src in work_files.items():
    dst = root / rel
    dst.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(src, dst)
PY

echo "上游源码已同步并重新应用 BLOC 改造。"
echo "请检查 git status / git diff，确认后提交并推送到 main 触发构建。"
