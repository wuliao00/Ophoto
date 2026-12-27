#!/usr/bin/env python3
"""PC 端验证 RTMPose 检出率（路线 B 前置验证，见 docs/pose-model-upgrade.md）。

在 PC 上用 rtmlib（pip install rtmlib onnxruntime，模型自动下载，免 mmcv/mmpose）
跑 RTMDet + RTMPose-m/l，拿仓库自带实拍样张（assets/demo + reference_masters）
对比检出率，确认 RTMPose 相对 BlazePose 的优势后再做 ncnn 集成。

用法:
    pip install rtmlib onnxruntime opencv-python numpy
    python3 tools/rtmpose_validate.py [--pose m|l] [--out report.json] [image ...]

默认扫描 assets/demo 与 assets/reference_masters 下的 jpg。
输出每张图的检出人数、平均关键点分、肩宽/身高占比（与端侧 SubjectSummary 对齐），
以及汇总检出率。RTMPose 系列 Apache-2.0，可商用。

注意：本脚本只做 PC 验证，不打包任何权重进 APK；端侧 ncnn 集成见文档清单。
"""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_DIRS = [ROOT / "app/src/main/assets/demo", ROOT / "app/src/main/assets/reference_masters"]


def collect_images(paths: list[str]) -> list[Path]:
    if paths:
        return [Path(p) for p in paths]
    out: list[Path] = []
    for d in DEFAULT_DIRS:
        if d.is_dir():
            out.extend(sorted(d.glob("*.jpg")))
    return out


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("images", nargs="*", help="图片路径（默认扫描 assets 样张）")
    ap.add_argument("--pose", choices=["m", "l"], default="m", help="RTMPose 档位（m/l）")
    ap.add_argument("--out", default="", help="报告 JSON 输出路径（默认只打印）")
    args = ap.parse_args()

    try:
        from rtmlib import Body, BodyPose
    except ImportError:
        print("缺少 rtmlib：pip install rtmlib onnxruntime", file=sys.stderr)
        return 2
    try:
        import cv2
        import numpy as np
    except ImportError:
        print("缺少 opencv/numpy：pip install opencv-python numpy", file=sys.stderr)
        return 2

    images = collect_images(args.images)
    if not images:
        print("没有找到样张图", file=sys.stderr)
        return 1

    detector = Body(mode="light")  # RTMDet-nano（Apache-2.0）
    pose = BodyPose(mode=args.pose, backend="onnxruntime")  # RTMPose-m/l（Apache-2.0）

    rows = []
    for img_path in images:
        img = cv2.imread(str(img_path))
        if img is None:
            rows.append({"image": img_path.name, "detected": False, "reason": "decode failed"})
            continue
        bboxes, _ = detector(img)
        if len(bboxes) == 0:
            rows.append({"image": img_path.name, "detected": False, "persons": 0})
            continue
        keypoints, scores = pose(img, bboxes)
        # 取置信度最高的一人，算肩宽/身高占比（COCO: 肩 5/6，踝 15/16）
        best = int(np.argmax(scores.mean(axis=1)))
        kp = keypoints[best]
        sc = scores[best]
        shoulder_w = float(np.linalg.norm(kp[5] - kp[6]) / img.shape[1])
        height = float((max(kp[15][1], kp[16][1]) - min(kp[0][1], kp[1][1], kp[2][1])) / img.shape[0])
        rows.append({
            "image": img_path.name,
            "detected": True,
            "persons": len(bboxes),
            "mean_score": round(float(sc.mean()), 4),
            "shoulder_width_norm": round(shoulder_w, 4),
            "height_norm": round(height, 4),
        })

    detected = sum(1 for r in rows if r.get("detected"))
    report = {
        "pose_model": f"RTMPose-{args.pose}",
        "detector": "RTMDet-nano",
        "total": len(rows),
        "detected": detected,
        "detection_rate": round(detected / len(rows), 4) if rows else 0.0,
        "rows": rows,
    }
    print(json.dumps(report, ensure_ascii=False, indent=2))
    if args.out:
        Path(args.out).write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"报告已写入 {args.out}", file=sys.stderr)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
