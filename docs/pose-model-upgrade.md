# 端侧姿态模型升级：Lite → Heavy → RTMPose

> 现状：`assets/ai/pose_landmarker_lite.task`（BlazePose GHUM，5.78MB，Apache-2.0）。
> 本文档记录两条升级路线、已落地的代码、以及 RTMPose 的 ncnn 集成清单。

## 1. Lite 为什么不准

MediaPipe BlazePose 官方 model card 的适用边界：**单人、距离 ≤4 米、头部必须可见**，
训练数据约 3 万张 AR 图 + 8.5 万张健身图。取景场景（远景人物、半身特写、夜景、
多人同框）大部分超出该分布；Lite 又是容量最小的一档。

- 换 **Heavy** 只解决容量问题（同一训练分布）；
- 换 **RTMPose**（COCO 系训练）才解决分布问题（多人/半身/遮挡/远景小目标）。

## 2. 路线 A：Lite → Heavy（已落地）

同一套 PoseLandmarker API、同一套 33 点索引，只换 `.task` 文件。

| 文件 | 大小 |
|---|---|
| `pose_landmarker_lite.task`（现役内置） | 5.78 MB |
| `pose_landmarker_full.task` | ≈9 MB |
| `pose_landmarker_heavy.task` | ≈30.7 MB（FP16） |

落地内容：

- `engine/pose/PoseModelTier.kt`：三档枚举 + 回退链（Heavy → Full → Lite）。
- `PoseLandmarkerEstimator`：按档位依次尝试，每档先 GPU delegate 后 CPU；
  `activeTier` 记录实际命中档位。默认 Heavy，缺文件自动回退 Lite（已内置，永远兜底）。
- 设置：高级设置 / v2 设置页可切换档位（`poseModelTier`，DataStore 持久化）。
- 拉取：`bash tools/download_pose_model.sh heavy`（校验大小 + 打印 SHA-256）。
  Full/Heavy 已在 `.gitignore` 里（Heavy ~30MB 不适合进 Git），下载后放 `assets/ai/`
  重新打包即可；只想发 Lite 的构建不下载也完全正常（自动回退）。

开 GPU delegate 后旗舰机（天玑 9400+）跑 Heavy 余量充足，以装机实测为准。

## 3. 路线 B：RTMPose（纯逻辑已落地，ncnn 待集成）

[open-mmlab/mmpose](https://github.com/open-mmlab/mmpose) 的 RTMPose，**Apache-2.0，
可闭源商用**，与本仓库 MIT 兼容。官方实测（ncnn FP16，骁龙 865）：

| 型号 | COCO AP | 参数量 | 骁龙865 单帧耗时 |
|---|---|---|---|
| RTMPose-t | 68.5 | 3.3M | 9.0 ms |
| RTMPose-s | 72.2 | 5.5M | 13.9 ms |
| RTMPose-m | 75.8 | 13.6M | 26.4 ms |
| RTMPose-l | 76.5 | 27.7M | 45.4 ms |
| RTMPose-l (384×288) | 78.3 | — | — |

骁龙 865 是 2020 年芯片，天玑 9400+ 跑 m 档做 30fps 取景分析余量很大（推断值，
装机实测为准）。姿势引导 5Hz 刷新就够，这类模型不必每帧跑（当前取景循环
约 1.5s 一轮，已满足）。

### 已落地的纯逻辑（可 JVM 全测）

- `engine/pose/CocoKeypoints.kt`：
  - `CocoKeypoints`：COCO 17 索引（肩 5/6、髋 11/12、踝 15/16）；
  - `RtmpPoseAdapter.summarize()`：COCO 17 → `SubjectSummary`，
    与 BlazePose 版一一对应（头部用鼻子+双眼+双耳，身高用踝点）；
  - `SimCcDecoder.decode()`：x/y 一维分类向量各取 argmax（RTMPose 后处理）；
  - `SkeletonNormalizer`：髋中点为原点、肩宽为尺度 + 关节角/余弦相似度。
- `engine/pose/PoseMatcher.kt`：归一化骨架 vs 姿势库模板（关节角画像 +
  离线 JSON 模板余弦相似度），最高分即推荐姿势。
- `tools/rtmpose_validate.py`：PC 端用 [Tau-J/rtmlib](https://github.com/Tau-J/rtmlib)
  在自带样张上对比检出率（`pip install rtmlib onnxruntime`）。

### ncnn 集成清单（下一步）

- 转换：[open-mmlab/mmdeploy](https://github.com/open-mmlab/mmdeploy) 官方支持转 ncnn；
  Android 相机/JNI 骨架抄 [nihui/ncnn-android-yolov8](https://github.com/nihui/ncnn-android-yolov8)。
  **只借骨架，别打包 demo 里的 YOLO 权重**（AGPL-3.0，与 MIT 发布冲突）；
  人体检测器换 RTMDet-nano 或 YOLOX-nano（Apache-2.0）。
- 前后处理参考 [zhouweigogogo/RTMPose-NCNN](https://github.com/zhouweigogogo/RTMPose-NCNN)
  （纯 C++）。后处理是 SimCC 解码：x/y 两个一维分类向量取 argmax。
- JNI 侧只负责产出 `List<CocoPoint>`，喂给 `RtmpPoseAdapter.summarize()`，
  肩宽推断距离、构图落位、焦段建议零改动。
- 要管「手放哪」就上 133 点全身模型：RTMW-l（384×288 输入 COCO-WholeBody AP 70.1）
  或 DWPose-l（66.5），rtmlib 里都有现成 ONNX；`PoseSkeletonSource.RTMW_133`
  已预留（前 17 点与 COCO 一致）。

### 关键点索引对照（33 → 17）

| 语义 | BlazePose 33 | COCO 17 |
|---|---|---|
| 鼻子 | 0 | 0 |
| 左/右肩 | 11 / 12 | 5 / 6 |
| 左/右髋 | 23 / 24 | 11 / 12 |
| 左/右踝 | 27 / 28 | 15 / 16 |
| 脚跟/脚尖/嘴部 | 29/30/… | 无（身高改用踝点） |

## 4. 姿势库：framing 接焦段（已落地）

- `PoseGuide.PoseFraming`：FULL_BODY（35mm）/ HALF_BODY（85mm）/ CLOSE_UP（85mm）。
  现有 12 个模板中「托腮」为半身，其余全身；`PoseTemplate.recommendedFocalMm`
  供焦段顾问直接消费。
- `FocalAdvisor.adviseWithPose()`：姿势蒙版打开且主体已检出时，取景范围优先于
  场景基线，再吸附到设备真实档位；蒙版关闭时与 `advise()` 完全一致。
- 取景器：`PoseGuideBar` 新增实时匹配提示（骨架 vs 当前模板，约 1.5s 刷新），
  如「姿势已到位，保持」/「当前更像『倚墙』，可切换看看」。

内置 12 个模板的匹配用「关节角画像」（`PoseMatcher.ANGLE_PROFILES`），对平移/尺度/
体型鲁棒，但**只有角度、没有朝向**：背影与正面几何完全一致，因此不参与自动推荐；
手臂下垂与手臂平举的肘角都在 170° 附近，也区分不开。这两类细粒度区分留给离线点模板
（`PoseMatcher.matchAgainstKeypointTemplates`，白模经 rtmlib 提取的归一化点余弦相似度）。

姿势库扩展（[leisure-cat/ai-photo-poses](https://github.com/leisure-cat/ai-photo-poses)，
代码 MIT、图片与数据 CC BY 4.0，署名 "Promicat (promicat.app)" 可商用打包）：

1. 白模图直接当懒人模式的姿势蒙版素材；
2. PC 上用 rtmlib（RTMPose-l/RTMW）离线提取每张白模的关键点，存成 assets 模板 JSON；
3. 端侧归一化（髋中点/肩宽）+ 关节角/余弦相似度，最高分即推荐姿势
   （`PoseMatcher.matchAgainstKeypointTemplates`，模板 JSON 格式：id → 归一化点列表）；
4. `framing` 标签接 FocalAdvisor（已打通）。

## 5. 两条工程提醒（已落地）

- **OneEuro 时序平滑**：`engine/pose/OneEuroFilter.kt` + `SubjectSmoother.kt`，
  肩宽推断距离稳定很多；设置页可开关（`poseSmoothingEnabled`）。
  连续漏检 3 轮后返回 null，上层退回纯场景信号。
- **分层跑**：当前取景循环约 1.5s 一轮（远低于 5Hz 上限），功耗与精度兼顾；
  也可以全帧重模型，实测决定。APK 已 265MB，多 30MB 模型不构成约束。

## 6. 建议顺序

1. `bash tools/download_pose_model.sh heavy`，装机实测 Heavy 收益（改动一行：设置里切档位）；
2. `python3 tools/rtmpose_validate.py` 拿实拍样张对比 RTMPose-m/l 检出率；
3. 确认优势后按 §3 清单做 ncnn 集成（JNI 产出 `CocoPoint`，逻辑层已就绪）。

## 7. 许可速查

| 资源 | 许可 | 商用 |
|---|---|---|
| MediaPipe Pose Landmarker（Lite/Full/Heavy） | Apache-2.0 | ✅ |
| RTMPose / RTMDet / RTMW / DWPose | Apache-2.0 | ✅ |
| ncnn-android-yolov8 骨架 | BSD-3-Clause | ✅（只借骨架） |
| YOLO 权重（demo 内） | AGPL-3.0 | ❌ 不打包 |
| ai-photo-poses 代码 | MIT | ✅ |
| ai-photo-poses 图片与数据 | CC BY 4.0 | ✅（署名 Promicat） |
