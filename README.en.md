# Ophoto · Pro Camera × 3D LUT Film Grading × On-Site Photo Assistant

[![CI](https://github.com/wuliao00/Ophoto/actions/workflows/ci.yml/badge.svg)](https://github.com/wuliao00/Ophoto/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/wuliao00/Ophoto?color=FF6A2B&label=APK%20Release)](https://github.com/wuliao00/Ophoto/releases/latest)
[![Platform](https://img.shields.io/badge/Android-API%2026--35%20(ColorOS%20%2F%20OxygenOS)-10B981)](https://developer.android.com)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

> **📥 Direct Signed APK Download**: [**Ophoto v2.3.0 Swift Pose**](https://github.com/wuliao00/Ophoto/releases/latest) · **中文文档**: [README.md](README.md) · **Changelog**: [CHANGELOG.md](CHANGELOG.md) · **Architecture**: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)

**Ophoto** (`com.ophoto`) is a clean-room open-source professional photography application tailored for **OPPO, OnePlus, and realme smartphones** (ColorOS / OxygenOS / realme UI) while remaining 100% compatible with standard Android 8.0+ devices.

## v2.0.0 · Quiet Vision design refresh

A token-driven redesign following the Ophoto v2 interactive prototype. Dark is for looking (viewfinder, gallery); paper is for reading (settings). Three hard rules: one solid gold action per screen, at most two floating info lines, every touch target ≥44dp.

- **Design system**: dark/paper palettes (`#0C0C0D` viewfinder, `#F4F1E9` warm ink, `#F4CE84` gold, `#F2EFE7` paper), a six-step type ladder (44 / 28 / 20 / 15 / 12 / 11), 30 hand-drawn 24-grid line icons.
- **Viewfinder**: one top status line (EV + mode), five 44dp right-edge keys (flash / grid / timer / frame / level), one bottom line (AI advice → meta → 14·24·48·72·120·AI focal bar → thumb · 76dp shutter · flip → filter / brightness / timer / composition / more). The persistent five-tab dock and stacked top capsules are gone; everything else lives in "More". AI advice hides itself below 60% confidence.
- **Settings (paper)**: four groups — shooting / output / viewfinder / about; gold switches, ink segmented control, bottom sheets for quality & watermark; every v1 setting is kept under "Advanced". Adds watermark (model signature / custom ≤20 chars), video quality and 16:9 / 1:1 / 3:2 center-crop aspect.
- **Gallery (new)**: two AI-picked cards, date-grouped 3-column grid, photos/favourites tabs, full-screen detail (AI line + favourite / edit / share / delete), multi-select action bar with delete confirmation. Favourites persist through a Room v1 → v2 migration.
- **Navigation**: the viewfinder is the root; gallery / settings / filters / field assistant / darkroom are reached from it and return with the back arrow or system back.

See [`docs/v2-design.md`](docs/v2-design.md) for tokens, wiring and the 390×844 local render checks.

## v2.1.0 · Steady Pose

The on-device pose model moves from MediaPipe Pose Landmarker **Lite** (5.78MB) to **Heavy** (30.66MB, float16, Apache-2.0, SHA-256 `64437af8…bc7b`). Same `PoseLandmarker` API and 33 landmarks, so the shoulder-width / tilt / subject-centre summary logic is unchanged. The loader requests the GPU delegate first and falls back to CPU; a new One Euro filter (`PoseSmoother`) smooths the seven continuous fields of `SubjectSummary` without touching the confidence gate. RTMPose / ncnn family swap is left for a PC comparison round.

## v2.2.0 · True Pose — RTMPose-m on ONNX Runtime

- Optional **RTMPose-m + YOLOX-tiny** engine on `onnxruntime-android:1.22.0` (CPU). 640px frame → YOLOX-tiny letterbox 416 → top 4 people → 4:3 padded 192×256 crop → RTMPose-m SimCC (17 COCO keypoints) → `SubjectSummary`. Shares `PoseEstimator`, the One Euro filter and all downstream logic with MediaPipe Heavy.
- Switch it in **Settings → 拍摄 → 姿态模型** (MediaPipe Heavy stays the default). Switching recreates the session and clears the smoother.
- On-device check (vivo V2156A, Android 11, Dimensity 700): init 671ms; per-frame 0.23–1.16s, warm portrait 0.41–0.43s; 14 demo images (10 positive / 4 negative) matched the PC reference exactly.
- Also fixed: the AI chip no longer shows "构图 0" when there is no subject.

## v2.3.0 · Swift Pose — ncnn CPU & 5Hz Refresh

- **ONNX Runtime → ncnn**: the optional RTMPose-m + YOLOX-tiny engine now runs on **ncnn 20261020** (BSD-3-Clause, vendored Android-Vulkan static libraries for arm64-v8a + armeabi-v7a, JNI loading straight from `AAssetManager`). The ONNX Runtime dependency, the old ORT estimator and both ONNX assets are removed; RTMPose-m uses fp32 ncnn weights, YOLOX-tiny uses fp16 weights, with the Focus stem and NMS implemented in Kotlin. Debug APK: 454.7MB → 367.0MB.
- **Pipeline**: 640px frame → YOLOX Focus 12×208×208 → ncnn Conv backbone → Kotlin NMS (score 0.25 / IoU 0.65) → top 4 people → 4:3 padded 192×256 crop → RTMPose-m SimCC (17 COCO keypoints) → `SubjectSummary` → One Euro filter → FocalAdvisor / CompositionAssist. Detector boxes match the former end2end ONNX exactly on all 14 test images (0 diff on PC).
- **On-device** (vivo V2156A, Android 11, Dimensity 700): `NcnnPoseInstrumentedTest` passes 10 positives / 4 negatives on CPU; init 0.63–0.79s; per-image 0.06–0.62s, warm portrait 0.11–0.13s without camera contention; about 2× faster than the v2.2.0 ORT version, with summaries aligned to ORT.
- **5Hz refresh**: the pose loop is decoupled from the 1.5s scene loop with a 200ms target; measured 4.96Hz for MediaPipe Heavy (GPU) and 4.79Hz for RTMPose-m (ncnn CPU, empty scene; a real subject adds pose inference time). Large GL readbacks (640px) now do one full-frame `glReadPixels` followed by CPU downsampling.
- **GPU acceleration**: the ncnn Vulkan path is implemented and verified on-device (`NCNN-VULKAN`, same 14-image results) but its 11.8s first-time initialization and 0.33–0.44s warm frames are 2.5–3.9× slower than CPU (0.11–0.13s) on this Mali-G57, so **ncnn CPU is the production path**; NNAPI retired together with ONNX Runtime.
- **Power / heat & default**: over 180s in the same viewfinder scene, MediaPipe Heavy used 155.2 CPU-seconds (86.2% of one core, 42.8°C CPU); RTMPose-m ncnn CPU used 319.1 CPU-seconds (177.3%, 50.6°C CPU) while running the detector only. **MediaPipe Heavy stays the default**; RTMPose-m is one tap away in Settings → 拍摄 → 姿态模型.
- **ABIs**: arm64-v8a + armeabi-v7a only (modern Android phones; x86/x86_64 emulator native libraries are no longer shipped). License texts live in `app/src/main/cpp/ncnn/LICENSES/`; model hashes are in `MODEL_NOTICE.txt`.

## Key Capabilities

1. **CameraX + Camera2 Pro Viewfinder**: Multi-lens physical camera discovery (Ultra-Wide, 1-inch Main, Medium Tele, Periscope Tele), manual ISO, shutter speed (`SENSOR_EXPOSURE_TIME`), EV, AE/AF lock, manual focus + 2.5x focus zoom, Kelvin white balance (`2500K–10000K`) + RGGB tint, rule-of-thirds / golden-spiral / diagonal / XPan overlays, live RGB histogram, Sobel focus peaking, and 96% highlight zebra stripes.
2. **Real-Time OpenGL ES 3.0 3D LUT Engine & Hardened Importer**: 12 built-in trademark-clean film & color presets, `.cube` 3D LUT import/export, `.filterpack` / `.json` sandboxed importer (protected against Zip-Slip, zip bombs, and executable payloads), `OPHOTO1:` share codes & optical QR codes, plus a draggable ColorOS **Master Mode Floating Overlay HUD** (`MasterOverlayService`).
3. **On-Site Photography Assistant**: Parametric shot inspiration blueprints with one-tap camera setup loading, 2D polar lighting diagrams, NOAA Golden/Blue Hour & Moon Phase calculator, multi-sensor DoF/hyperfocal & ND1000 calculators, departure checklists, and portrait/street direction talk lines.
4. **Non-Destructive Darkroom Editor**: Interactive cubic RGB tone curve, 8-band HSL mixer, crop/straighten, radial/linear local masks, gallery signature frames, and one-toggle EXIF GPS privacy stripping.

## Build & Verify

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease
```

The Release build currently has R8 minification and resource shrinking disabled; it still packages the Baseline Profile. CI covers unit tests, Debug/Release lint, Debug APK and instrumented-test compilation, committed Room schema consistency, and the non-minified Release build. Robolectric `android-all` artifacts are cached and unit tests run with `-Drobolectric.offline=true` after an exact cache hit.

Stable releases require a successful CI run on the exact commit and the four official `OPHOTO_RELEASE_*` signing secrets. Publishing also requires `OPHOTO_RELEASE_TOKEN` with Contents Write and Workflows Write because GitHub's built-in token cannot create a release tag on commits that change workflows. There is no temporary-keystore fallback. Existing stable tags/releases are never edited or overwritten. **With the maintainer's explicit authorization, v1.9.0 introduces a long-lived official signer. It cannot upgrade v1.8.1 or older installations; back up data, uninstall the old version, then install v1.9.0.** Future releases must retain this signer. Any deliberate signer change must explicitly set `OPHOTO_RELEASE_BASELINE_CERT_SHA256` to the intended 64-hex-character certificate SHA-256 baseline; silent certificate drift is rejected.

Filter sandbox limits match `FileSandboxValidator`: 10 MB per file/archive entry, 28 MB total uncompressed data, and at most 32 entries.
