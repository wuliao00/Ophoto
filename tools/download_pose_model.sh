#!/usr/bin/env bash
# 下载 MediaPipe Pose Landmarker 模型到 assets/ai/（路线 A：lite → heavy）。
#
# 用法:
#   bash tools/download_pose_model.sh heavy   # 只下 Heavy（推荐，旗舰机）
#   bash tools/download_pose_model.sh full    # 只下 Full
#   bash tools/download_pose_model.sh lite    # 重新下 Lite（校验现役文件）
#   bash tools/download_pose_model.sh all     # 三档全下
#
# 许可：Apache-2.0（Google LLC, mediapipe），原样打包，完全离线运行。
# 注意：模型文件不直接提交进仓库（Heavy ~30MB），本脚本拉取后放入 assets/ai/，
# App 侧按 PoseModelTier.fallbackChain() 自动回退（Heavy → Full → Lite）。
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DEST="$ROOT/app/src/main/assets/ai"
mkdir -p "$DEST"

BASE="https://storage.googleapis.com/mediapipe-models/pose_landmarker"
declare -A URLS=(
  [lite]="$BASE/pose_landmarker_lite/float16/latest/pose_landmarker_lite.task"
  [full]="$BASE/pose_landmarker_full/float16/latest/pose_landmarker_full.task"
  [heavy]="$BASE/pose_landmarker_heavy/float16/latest/pose_landmarker_heavy.task"
)
declare -A FILES=(
  [lite]="pose_landmarker_lite.task"
  [full]="pose_landmarker_full.task"
  [heavy]="pose_landmarker_heavy.task"
)

download_one() {
  local tier="$1"
  local url="${URLS[$tier]}"
  local file="${FILES[$tier]}"
  local out="$DEST/$file"
  echo "==> $tier: $url"
  curl -fL --retry 3 -o "$out" "$url"
  local bytes
  bytes=$(stat -c%s "$out" 2>/dev/null || stat -f%z "$out")
  echo "    saved: $out ($bytes bytes)"
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$out"
  elif command -v shasum >/dev/null 2>&1; then
    shasum -a 256 "$out"
  fi
  # Lite 的已知校验值（MODEL_NOTICE.txt）：不匹配则报错
  if [ "$tier" = "lite" ]; then
    local expected="59929e1d1ee95287735ddd833b19cf4ac46d29bc7afddbbf6753c459690d574a"
    local actual
    actual=$(sha256sum "$out" 2>/dev/null | awk '{print $1}' || shasum -a 256 "$out" | awk '{print $1}')
    if [ "$actual" != "$expected" ]; then
      echo "ERROR: lite SHA-256 mismatch (got $actual)" >&2
      exit 1
    fi
    echo "    lite SHA-256 verified."
  fi
}

TIER="${1:-heavy}"
case "$TIER" in
  lite|full|heavy) download_one "$TIER" ;;
  all) download_one lite; download_one full; download_one heavy ;;
  *) echo "usage: $0 [lite|full|heavy|all]" >&2; exit 2 ;;
esac

echo "Done. Rebuild APK to bundle the new model (assembleRelease)."
echo "App default tier is Heavy; if the file is absent it falls back to Lite automatically."
