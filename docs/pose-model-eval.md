# 姿态模型 PC 冒烟对比（v2.1.0）

这不是真机基准，也不是带人工标注的检出率：只用仓库自带的 19 张 `assets/demo/*.jpg` 做了一次
同图、同门槛的可复现冒烟对比，用来回答「lite → heavy 够不够，要不要换 RTMPose 家族」。

## 设置

- 环境：Windows · Python 3.13 · CPU。
- MediaPipe：`mediapipe` 1.5.0 tasks（`PoseLandmarker`，IMAGE 模式，`num_poses=1`，
  `min_pose_detection_confidence=0.4`、`min_pose_presence_confidence=0.4`、`min_tracking_confidence=0.4`）。
  - `pose_landmarker_lite.task`：5,777,746 B，SHA-256 `59929e1d…74a`
  - `pose_landmarker_heavy.task`：30,664,242 B，SHA-256 `64437af838a65d18e5ba7a0d39b465540069bc8aae8308de3e318aad31fcbc7b`
  - 判定与 App 的 `summarize()` 一致：**鼻 (0) + 双肩 (11/12) 的平均 visibility ≥ 0.3** 才计「检出」。
- RTMPose：`rtmlib`（`Body(mode="balanced", backend="onnxruntime", device="cpu")`）=
  YOLOX-m 人体框（640）+ RTMPose-m SimCC（256×192，body7，17 点，COCO）。
  - 模型来自 OpenMMLab 官方 onnx_sdk zip（`rtmpose-m…e48f03d0…zip`、`yolox_m…c2c7a14a…zip`），Apache-2.0。
  - 判定：**17 点 score 的均值（取最可信的一人）≥ 0.4** 才计「检出」。
- 两组门槛都沿用各框架自己的 0.4 置信阈值，未做标定；RTMPose 的 17 点与 BlazePose 的 33 点
  不能逐点名对齐，只能比「有没有一个够可信的人」。

## 结果

| 图片 | lite vis | heavy vis | RTMPose-m best |
|---|---:|---:|---:|
| action.jpg | 0.000 | 0.000 | 0.398 |
| architecture.jpg | 0.000 | 0.000 | 0.172 |
| architecture_spiral.jpg | 0.000 | 0.000 | 0.342 |
| daystreet.jpg | 0.000 | 0.000 | 0.728 |
| film_retro_cafe.jpg | 0.000 | 0.000 | 0.499 |
| forest_moss_mist.jpg | 0.000 | 0.000 | 0.162 |
| gourmet.jpg | 0.000 | 0.000 | 0.154 |
| gourmet_artisan_bistro.jpg | 0.000 | 0.000 | 0.446 |
| landscape.jpg | 0.000 | 0.998 | 0.318 |
| landscape_amber_sunset.jpg | 0.000 | 0.000 | 0.318 |
| mono_street_slice.jpg | 1.000 | 1.000 | 0.725 |
| night_neon_street.jpg | 0.000 | 0.000 | 0.879 |
| portrait.jpg | 0.993 | 0.999 | 0.592 |
| portrait_softglow.jpg | 0.999 | 0.997 | 0.670 |
| portrait_sunlight.jpg | 0.993 | 0.989 | 0.610 |
| street.jpg | 0.000 | 0.000 | 0.750 |
| studio.jpg | 1.000 | 1.000 | 0.641 |
| travel.jpg | 0.000 | 1.000 | 0.756 |
| travel_coastal_cyan.jpg | 0.000 | 0.000 | 0.151 |

汇总（门槛见上）：

| 模型 | 计检出 / 19 |
|---|---:|
| MediaPipe Pose Landmarker **lite** | 5 |
| MediaPipe Pose Landmarker **heavy** | 7 |
| RTMPose-m (balanced) | 11 |

## 怎么读

- heavy 比 lite 多过的 2 张是 `landscape.jpg` 与 `travel.jpg`。前者是低置信度的弱人形
  （会不会是误检需看原图）；后者是真有人的旅行照。也就是说：**容量提升有收益，但幅度有限**。
- 远景 / 街区多人的 `daystreet.jpg`、`night_neon_street.jpg`、`street.jpg`，MediaPipe 家族
  （lite / heavy）在 0.3 的 visibility 门槛下**都没出人**，而 RTMPose-m 给到 0.73–0.88：
  这是分布问题，不是容量问题。与「lite 适用边界 = 单人 / ≤4m / 头部可见」的判断一致。
- RTMPose 对无人/弱人图（architecture、forest、gourmet…）也会给出低分框（0.15–0.34，未过 0.4 门槛）。
  换家族后仍要保留这道门槛与下面的平滑。

## 结论 & 下一步

- v2.1.0 先交付了 **heavy + GPU 优先 / CPU 兜底 + 1€ 滤波**：同 API、零迁移风险、立刻可用。
- 这份冒烟对比**初步支持**「下一步把 RTMPose 接进端侧」：多人 / 小目标才是本 App 的主要缺口。
  真要换家族还需要：带标注的实拍集 + 端侧耗时/功耗实测 + ncnn（或 ONNX Runtime Mobile）集成；
  17 点 COCO → 肩 5/6、髋 11/12、踝 15/16 的索引映射与 `PoseSmoother` 说明见 CHANGELOG。
- 复现：本机 `.venv` 里装有 `rtmlib` / `onnxruntime` / `mediapipe`，脚本只用于 PC 对比，
  **没有**给 Android 工程添加任何 Python/ONNX 依赖。

## v2.2.0 真机实测（vivo V2156A · Android 11 · MT6833 / Dimensity 700 · 8GB）

真机 `RtmpPoseInstrumentedTest`（androidTest，640px demo 图，ONNX Runtime CPU）：

- 初始化 ONNX Runtime + 两个 session：**671ms**（`RtmpPoseEstimator` 构造，`delegate=ORT-CPU`）。
- 单张 `estimate`（含 detector + 最多 4 个 pose 候选）：
  portrait .630 / 843ms，portrait_softglow .675 / 642ms，portrait_sunlight .589 / 1156ms，
  studio .646 / 351ms，travel .733 / 354ms，mono_street_slice .731 / 751ms，daystreet .755 / 1054ms，
  night_neon_street .864 / 923ms，street .705 / 347ms，gourmet_artisan_bistro .448 / 738ms。
- 负例：architecture 390ms、landscape 267ms、gourmet 233ms、travel_coastal_cyan 236ms → 均未检出。
- 预热 portrait：**411 / 407 / 425ms**。
- 整条 14 图用例：**11.17s，OK**。
- 相机循环切换（真机 UI 实测）：设置页「姿态模型」在 MediaPipe Heavy ↔ RTMPose-m 间两次往返，
  值均正确持久化；返回取景器后进程未重启（同一 pid）。12s 采样：RTMPose-m 12.4 CPU-s / RSS 503MB / 63 线程，
  MediaPipe Heavy 8.6 CPU-s / RSS 587MB / 69 线程——引擎切换在相机扫描循环中真实生效。
- 该机默认仍是 MediaPipe Heavy（`设置 → 拍摄 → 姿态模型` 可切 RTMPose-m）——RTMPose 单帧 0.4–1.1s 偏重，
  要定它为默认还需要测耗电 / 发热与相机帧率。
- 真机注意：vivo 的 freezer 会在没有前台 Activity 约 2–3 秒后冻住进程
  （`/proc/<pid>/cgroup` → `freezer:/frozen`）。跑这个用例时先 `am instrument`，再把 MainActivity
  `am start -n com.ophoto/.MainActivity` 拉前台，即可 11s 跑完（不拉前台会被冻住，看起来像卡死）。
- 未做：ncnn 移植、NNAPI / GPU EP、5Hz 刷新（仍是 1.5s 扫描节奏）。

复现：`gradlew testDebugUnitTest`（100 项）→ `gradlew assembleDebug assembleDebugAndroidTest` →
adb install 主包与测试包 → `adb shell am instrument -w -e class com.ophoto.engine.pose.RtmpPoseInstrumentedTest com.ophoto.test/androidx.test.runner.AndroidJUnitRunner`。
逐图结果写到 `/sdcard/Android/data/com.ophoto/files/diag-rtm-test.txt`。
