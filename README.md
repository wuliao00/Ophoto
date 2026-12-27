# Ophoto · 专业相机 × 3D LUT 胶片滤镜 × 摄影现场助手

[![CI](https://github.com/wuliao00/Ophoto/actions/workflows/ci.yml/badge.svg)](https://github.com/wuliao00/Ophoto/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/wuliao00/Ophoto?color=FF6A2B&label=APK%20Release)](https://github.com/wuliao00/Ophoto/releases/latest)
[![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B%20(ColorOS%20%2F%20OxygenOS%20%2F%20realme%20UI)-10B981)](https://developer.android.com)
[![Stack](https://img.shields.io/badge/Kotlin%202.0-Compose%20%2B%20Camera2%20%2B%20OpenGL%20ES%203.0-E5B869)](app/)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

> **📥 直接下载手机 APK 安装包（GitHub Releases）**：[**Ophoto v2.3.0 Swift Pose 正式签名版**](https://github.com/wuliao00/Ophoto/releases/latest) · **更新日志**: [CHANGELOG.md](CHANGELOG.md)
> **英文文档 / English README**: [README.en.md](README.en.md) · **架构与安全规范**: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) · **浏览器实时光学预览台**: [`docs/web-studio/index.html`](docs/web-studio/index.html)

**Ophoto**（包名：`com.ophoto`）是一款专为 **OPPO / OnePlus（一加）/ realme 真我（ColorOS 13–17 / OxygenOS / realme UI）** 深度打磨、同时完整兼容主流 Android 8.0+（API 26–35）机型的**专业光学相机、实时 3D LUT 胶片调色、系统大师模式悬浮窗与摄影现场助手一体化应用**。

---

## v2.0.0 界面重做 · Quiet Vision

按《Ophoto v2 交互原型（优化版）》重新收敛的一套设计系统与三个主页面。暗色留给看图的取景器与图库，纸面留给读字的设置页；**一屏一金、悬浮信息 ≤2 条、触控 ≥44dp** 三条硬约束贯穿始终。

- **设计系统**：暗色 / 纸面两套令牌（`#0C0C0D` 取景底、`#F4F1E9` 暖白字、`#F4CE84` 唯一主操作金、`#C9973F` 选中描边、`#F2EFE7` 纸面）；Display 44 / Title 28 / Headline 20 / Body 15 / Caption 12 / Mono 11 六级字阶；30 枚 24 网格 · 1.75 描边线性图标。
- **取景器**：顶部一条状态行（EV + 模式）+ 右缘五枚 44dp 快捷键（闪光 / 网格 / 定时 / 画幅 / 水平仪）+ 底部一条主线（AI 一句 → 参数一行 → 14·24·48·72·120·AI 焦段条 → 缩略图·快门·翻转 → 滤镜 / 亮度 / 定时 / 构图 / 更多）。v1 常驻的五格底部标签栏与顶部多行胶囊收掉，其余能力进「更多」下拉。AI 置信度 <60% 自动隐藏。
- **设置**：纸面底 + 拍摄 / 输出 / 取景 / 关于四组卡片；开关金色、分段深墨、选项走底部面板；v1 的全部设置项保留在「更多 → 高级设置」。新增**水印**（关闭 / 机型签名 / 自定义 ≤20 字）、录像规格与 16:9 / 1:1 / 3:2 画幅裁切。
- **图库（新）**：AI 精选两卡 + 今天 / 昨天 / 更早日期分组 + 三列 1:1 缩略图 + 照片 / 收藏 tab；点图全屏详情（AI 结论 + 收藏 / 编辑 / 分享 / 删除）；多选动作条 + 删除确认；收藏落库（Room v1 → v2 迁移）。
- **导航**：取景器为根；缩略图 → 图库，更多 → 调色库 / 现场助手 / 设置，图库详情「编辑」→ 暗房；左上角返回或系统返回回到来处。

设计令牌、清单与本地渲染核对图见 [`docs/v2-design.md`](docs/v2-design.md)。

---

## v2.1.0 姿态模型升级 · Steady Pose

- **lite → heavy**：`pose_landmarker_heavy.task`（Google MediaPipe Pose Landmarker Heavy，float16，30,664,242 字节，SHA-256 `64437af8…bc7b`，Apache-2.0）替换 lite（5,777,746 字节）。同一 `PoseLandmarker` API、同一套 33 点索引，肩宽 / 肩倾斜 / 主体中心 / 身高占比汇总逻辑零改动。
- **为什么换**：官方 lite 的适用边界是单人 / ≤4m / 头部可见；远景人物、半身特写、夜景、多人同框大部分超出该分布。heavy 是同一 BlazePose 家族里容量最大的一档（RTMPose / ncnn 换家族方案待 PC 对比后再议）。
- **GPU 优先，CPU 兜底**：先请求 GPU delegate，设备拒绝自动退回 CPU；`delegateName` 记录实际生效的委托。
- **1€ 滤波**：新增 `PoseSmoother` 对 SubjectSummary 的 7 个连续量逐通道自适应低通——静止时压住 ±2% 的检测抖动，大幅移动时立刻跟上；置信度保持原值，不改变门槛判定。切换懒人 / 专业时清零。
- **PC 冒烟对比**（[`docs/pose-model-eval.md`](docs/pose-model-eval.md)）：19 张 demo 图上过门槛 lite 5 → heavy 7 → RTMPose-m 11；远景 / 街区多人图 MediaPipe 家族漏检而 RTMPose-m 有 0.73–0.88，初步支持下一轮换家族。
- APK 约 +25MB；本轮未做真机检出率量化，提升以装机实测为准。

---

## v2.2.0 姿态模型 · True Pose（RTMPose-m on ONNX Runtime）

- **换家族验证落地**：新增可选引擎 **RTMPose-m + YOLOX-tiny**（ONNX Runtime Android 1.22.0，CPU）。管线：640 长边取景帧 → YOLOX-tiny letterbox(416) → 取最高分 4 人 → 4:3 外扩裁切 192×256 → RTMPose-m SimCC（17 点 COCO）→ `SubjectSummary`。与 MediaPipe Heavy 共用 `PoseEstimator` 接口、1€ 滤波与全部下游（FocalAdvisor / CompositionAssist 零改动）。
- **怎么用**：设置 → 拍摄 → **姿态模型**，在 MediaPipe Heavy（默认）与 RTMPose-m 之间切换；切模型会重建 session 并清空 smoother。
- **真机实测**（vivo V2156A · Android 11 · Dimensity 700 · 8GB）：初始化 671ms；单帧 0.23–1.16s，预热 portrait 0.41–0.43s；14 张 demo 图 10 正 4 负，与 PC 预期全部一致（street .705 / night_neon_street .864 / daystreet .755 / portrait .630 …）。
- **默认仍 MediaPipe Heavy**：这台机器上 RTMPose 单帧 0.4–1.1s 偏重；想试精度可在设置里切换。
- 资产与许可：[`MODEL_NOTICE.txt`](app/src/main/assets/ai/MODEL_NOTICE.txt)；对比与实测细节：[`docs/pose-model-eval.md`](docs/pose-model-eval.md)。另修：AI 胶囊不再在无主体时显示「构图 0」。

---

## v2.3.0 姿态引擎 · Swift Pose（ncnn CPU + 5Hz Refresh）

- **ncnn 接棒 ONNX Runtime**：RTMPose-m + YOLOX-tiny 迁移到 **ncnn 20261020**（BSD-3-Clause，Android-Vulkan 静态库，arm64-v8a + armeabi-v7a；JNI 直接自 `AAssetManager` 加载模型）。移除 `onnxruntime-android`、旧 ORT 实现与两块 ONNX；运行时模型改为 4 个 ncnn 文件（RTMPose-m **fp32**，YOLOX-tiny fp16 + Focus 在 Kotlin，NMS 在 Kotlin）。APK debug 454.7MB → 367.0MB。
- **管线**：640 长边取景帧 → YOLOX Focus `12×208×208` → ncnn Conv 主干 → Kotlin NMS（阈值 0.25 / IoU 0.65）→ 前 4 人 4:3 裁切 192×256 → RTMPose-m SimCC（17 点）→ `SubjectSummary` → 1€ 滤波 → FocalAdvisor / CompositionAssist。检测框在 14 张 demo 图上与旧 end2end ONNX 完全一致（PC 0 diff）。
- **真机验证**（vivo V2156A · Android 11 · Dimensity 700）：`NcnnPoseInstrumentedTest` 14 图（10 正 / 4 负）CPU 全通过；初始化 **0.63–0.79s**；单图 **0.06–0.62s**，预热 portrait **0.11–0.13s**（无相机竞争）；比 v2.2.0 的 ORT 版单图约 2× 快，摘要数值与 ORT 版基本对齐。
- **5Hz 刷新**：姿态循环与 1.5s 场景循环解耦，目标 200ms；真机实测 MediaPipe Heavy（GPU）**4.96Hz**、RTMPose-m（ncnn CPU，空场景）**4.79Hz**（有主体时受姿态推理耗时限制）。640px GL 回读改为整帧一次 `glReadPixels` 后降采样。
- **GPU 加速**：ncnn Vulkan 路径已实现并真机验证（`NCNN-VULKAN`，14 图结果一致），但该机首次初始化 **11.8s**、预热 0.33–0.44s，比 CPU 的 0.11–0.13s 慢 2.5–3.9×，因此默认走 **ncnn CPU**；NNAPI 随 ONNX Runtime 退役。
- **功耗 / 发热与默认**：180s 同场景实测 MediaPipe Heavy 155.2 CPU-s / 86.2% 单核 / CPU 42.8°C；RTMPose-m ncnn CPU 319.1 CPU-s / 177.3% / 50.6°C（空场景仅检测器）。**默认仍为 MediaPipe Heavy**；设置 → 拍摄 → 姿态模型可切 RTMPose-m。
- **ABI**：仅保留 arm64-v8a + armeabi-v7a（现代 Android 真机；x86/x86_64 模拟器不再提供原生库）。许可：ncnn / glslang 文本在 `app/src/main/cpp/ncnn/LICENSES/`，模型 SHA-256 在 [`MODEL_NOTICE.txt`](app/src/main/assets/ai/MODEL_NOTICE.txt)，细节见 [`docs/pose-model-eval.md`](docs/pose-model-eval.md)。

---

## 核心特性总览

### 1. 专业相机与多摄取景器（`CameraX` + `Camera2Interop`）
- **全模式拍摄矩阵**：拍照、专业手动（Pro）、人像、夜景、视频录制、慢门长曝光（光轨/流水）、连拍与 **AEB 包围曝光（-2EV / 0EV / +2EV）**、倒计时快门（3s / 5s / 10s）。
- **OPPO 多物理镜头动态识别**：通过 `CameraCharacteristics` 自动枚举超广角（0.6x / 14–16mm）、大底主摄（1x / 23–24mm）、中焦人像（2x–3x / 48–70mm）、潜望长焦（3.5x–6x / 85–135mm）及前摄，并适配 Find N 系列折叠屏双栏自适应布局（`NavigationRail` + 分栏工作台）。
- **真手动光学控制**：
  - 手动感光度 ISO（50–6400 硬件真实范围裁剪）、手动快门速度（1/8000s 至慢门秒级 `SENSOR_EXPOSURE_TIME`）
  - 曝光补偿 EV（-3.0 至 +3.0 EV）、一键 **AE/AF 测光对焦锁定**
  - 白平衡预设（自动 / 日光 / 阴天 / 钨丝灯 / 荧光灯）与 **2500K–10000K 色温 + 红绿洋红（RGGB 通道增益）**精细微调
  - 手动对焦距离推杆（`LENS_FOCUS_DISTANCE`）+ **2.5x 对焦放大窗**
- **专业监看 HUD 辅助**：
  - **构图线系统**：九宫格、斐波那契黄金螺旋、对角线、中心十字准星、画幅遮幅（4:3 / 3:2 / 16:9 / 1:1 / 21:9 / XPan 65:24）与**重力传感器实时电子水平仪**
  - **曝光与对焦监看**：实时 RGB + 亮度直方图、**Sobel 边缘检测峰值对焦（红 / 绿 / 蓝 / 黄 + 阈值调节）**、**96% 高光溢出斑马纹**与死黑裁切百分比告警

### 2. 界面重做（v1.6.0 · Quiet Chrome）

- **清晰**：接入 Inter（400/500/600/700），正文/标题/标签同族；读数单独使用 tabular 等宽；文字只保留主/次/辅助三级，对比度约 18:1 / 7:1 / 4.6:1；全应用只用一种强调色（黄铜金）。
- **顺从**：取景 4 秒无操作自动淡出顶部读数与底部工具行，轻触唤回，长按进入纯构图模式；暗房轻点画面即隐去全部控件，双击对比原片。
- **深度**：滤镜、亮度、专业参数、暗房检查器全部改为从底部/工具条延伸出来的材质面板，带拖拽指示条与弹簧动画，背景只轻微压暗，调参时仍看得到画面。
- **拍完就能看到成片**：拍照写入 `capture_record` 并把 URI 交给暗房，暗房首次打开即显示刚拍的这张；底部新增「最近成片」胶片条。
- **真实示例素材**：调色库与现场助手改用内置三张实拍底片（窗光人像 / 雨夜街拍 / 晨雾湖景），每款预设的缩略图按分类匹配底片后逐张现算（后台线程），替代所有卡片共用一张几何测试图的做法。

### 3. 实时 GPU 3D LUT 着色器、安全滤镜导入与大师模式悬浮窗
- **OpenGL ES 3.0 零拷贝取景着色管线（`GlFilterShaderProgram`）**：
  `OES 相机纹理 ──▶ 曝光 EV ──▶ 色温/色调矩阵 ──▶ 对比度/饱和度 ──▶ 硬件三线性插值 3D LUT (sampler3D) ──▶ 高光/阴影分离色调与暗部褪色 ──▶ 胶片颗粒与光学暗角 ──▶ Sobel 峰值对焦 & 斑马纹`
- **内置 12 款 100% 原创无商标风险色彩预设**：
  `青绿胶片`、`城市夜景`、`琥珀暖阳`、`银盐纪实`、`柔雾清透人像`、`海风青蓝`、`赤陶人文`、`森系微光`、`旧日暖笺`、`极简几何`、`食光暖味`、`雾银低反差`——每款预设同时内置实时渲染管线参数与 **OPPO 原生相机大师模式参考参数（底色 / 柔光 / 影调 / 饱和度 / 冷暖 / 青品 / 锐度 / 暗角 + ISO / 快门 / EV / 色温建议）**。
- **沙盒安全滤镜导入与生态兼容（`FilterImporterImpl` + `FileSandboxValidator`）**：
  - 原生支持 **`.cube` 3D LUT**（`LUT_3D_SIZE ≤ 64`、文件 `≤ 10MB`、防脚本注入校验）、**`.json` 参数包**、**`.filterpack` / `.zip` 标准滤镜包**（`manifest.json` + 版本兼容检查 + Zip-Slip 路径穿越拦截 + Zip 炸弹体积拦截 + 可执行/脚本载荷拦截）。沙盒上限以 `FileSandboxValidator` 为准：单文件/单条目 `10MB`、解压总量 `28MB`、最多 `32` 个条目。
  - 支持 **`OPHOTO1:` 离线口令与标准 UTF-8 二维码分享/导入**（ZXing 编码，M 级容错），并兼容社区大师预设 JSON 格式（`presets[].sections[].items[]`）无损解析映射。
  - 支持将任意内置/自建滤镜**一键反向烘焙导出为标准 `.cube` 文件**，直接用于 DaVinci Resolve / Premiere Pro / Photoshop / 第三方相机。
- **系统相机大师模式半透明悬浮窗（`MasterOverlayService`）**：
  - 通过 `SYSTEM_ALERT_WINDOW` 提供 **标准大师卡 / 紧凑胶囊 / 迷你悬浮球** 三种形态，支持手指自由拖拽避让取景主体、左右切换预设、一键拉起 ColorOS 系统原生相机，并内置 **ColorOS 14–17 侧载受限设置解锁指引**。

### 4. 摄影现场助手（Field Assistant）
- **场景镜头灵感卡**：覆盖人像写真、街头人文、蓝调夜景、自然风光、美食静物、建筑极简等高频实拍场景，内置**参数化构图与光线方向蓝图 Canvas**、机位姿势拆解、没带反光板/脚架时的现场替代方案，支持**一键将焦段、滤镜、曝光补偿、色温与构图辅助线直接装载进相机取景器开拍**。
- **俯视灯位与自然光雷达图谱**：极坐标 Canvas 直观标示人物、机位、主光角度、轮廓逆光与反光板补光夹角及光比。
- **6 合 1 现场光学与天文计算器（`FieldCalculators`）**：
  - **NOAA 天文黄金时刻 & 蓝调时刻 & 太阳高度角**（内置香港维港、深圳湾、广州塔、上海外滩、北京角楼、杭州西湖、成都、大理洱海、台北象山、东京涩谷经纬度时区预设，亦支持任意自定义经纬度）
  - **朔望月相照明度与银河/月夜实拍建议**
  - **多画幅等效 35mm 焦距与水平/对角视场角（FoV）换算**（1/2.55" / 1/1.56" / 1/1.4" / 1.0 英寸大底 / APS-C / 全画幅）
  - **光学景深（DoF）近界、远界与超焦距计算**
  - **ND8 / ND64 / ND1000 减光镜慢门快门换算 + 一键 10 档 B 门震动倒计时器**
- **出发器材核对清单 & 现场破冰引导话术 & 每日拍摄挑战 & 光学词汇图解**：Room 本地持久化勾选状态，陌生人街拍破冰与人像手部动作引导话术一键复制。

### 5. 无损暗房编辑器与大师签注相框
- **本地单张精修 & 批量套用预设**：支持撤销/重做历史栈（`EditHistoryEntity`）、按住前后原片对比、自由/比例裁剪与水平校正、局部径向/线性遮罩、单调三次样条 **交互式 RGB 曲线（Master Tone Curve）**、**8 色相通道 HSL 混色器**、胶片颗粒、暗角与 3×3 卷积锐化。
- **大师签注艺术相框与隐私保护**：内置纯白画廊卡纸、曜石黑金大师签注、35mm 胶片底片三种高分辨率相框水印，支持**一键抹除 GPS 经纬度隐私元数据**并保存至系统相册 `Pictures/Ophoto`。

---

### 6. 取景亮度与黑场诊断（v1.5.0 · Luminous Finder）
- **观感与成片曝光解耦**：5 档取景亮度方案（`自然原片 0EV` / `均衡提亮 +0.7EV` / `明亮取景 +1.3EV` / `棚拍高调 +2.0EV` / `手机式观感`）+ 1Hz 真实帧自适应提亮，只抬亮屏幕观感，JPEG/RAW 仍按用户 EV 曝光。
- **绑定逐级降级**：`UHD 预览 + 拍照 + 录像` → `标准全量` → `仅拍照` → `仅预览`，任一段成功即出画；全部失败给出可读原因（被占用 / 权限被拦截 / 无兼容组合）。
- **一键修复黑屏**：清空手动 ISO / 快门 / EV、恢复 AE/AWB 自动、切明亮取景并重绑会话。
- **相机体检卡**：显示真实预览分辨率、录像与高像素降级状态，并可测量一帧真实传感器亮度（独立 `32×32` YUV 探针，读完即释放，不写相册），内置最近运行日志。
- **真实帧监看**：实测亮度测光条、实时直方图、网格化 96% 高光斑马纹，全部来自真实预览帧。

---

### v1.12.0 · 参考图叠层 × AI 焦段 × 智能构图 × 端侧姿态模型

- **参考图叠层**：取景中央按 2.39:1 / 16:9 / 3:2 / 4:3 / 1:1 / 4:5 画幅叠入参考照片（透明度 10–90%、可镜像），金色虚线框 + 四角标对位；内置 21 张参考图（构建期由母版照片生成 150 个高清多画幅版本，约 170MiB 只进 APK 不进仓库），也可从相册选任意照片（端侧解码、不上传）；每张参考图带构图要点与推荐焦段，一键切到对应焦距再对位。
- **AI 焦段顾问**：`FocalAdvisor` 纯逻辑引擎融合场景信号、主体距离（端侧姿态模型肩宽推断）与设备真实变焦档位（对数吸附），在取景底部给出带置信度与理由的等效焦距建议（如「85mm · 人像压缩感 · 82%」），点按即应用；近距离拍人像自动退焦并提示后退，夜景绝不推长焦。
- **智能构图辅助**：关闭 / 单网格 / 全网格 / 智能构图四模式；智能模式按场景自动选网格，并以姿态模型的主体位置给出最近三分点（呼吸金圈 + 虚线引导 + 人话提示 + 落位评分）。
- **端侧模型**：MediaPipe Pose Landmarker（v2.1.0 起为 Heavy，`assets/ai/pose_landmarker_heavy.task`，Apache-2.0），离线推理主体中心/头/肩宽/身高/肩倾斜；检测不到主体时自动退回纯场景信号。叠加 4 个 ABI 原生库与高清参考图库后 Release APK 超过 200MB。


## 分层工程目录结构

```text
app/src/main/java/com/ophoto/
├── core/
│   ├── device/OppoDeviceInspector.kt       # ColorOS/OxygenOS/realme 机型识别与物理多摄参数探测
│   ├── permission/CameraPermissionHelper.kt# 运行时最小权限与悬浮窗状态检查
│   ├── security/FileSandboxValidator.kt    # Zip-Slip / Zip 炸弹 / 可执行载荷安全沙盒校验器
│   ├── storage/MediaStoreSaver.kt          # Scoped Storage 相册写入与 GPS 元数据隐私抹除
│   └── log/SafeLogger.kt                   # 自动脱敏安全日志
├── engine/
│   ├── camera/                             # ICameraEngine 接口与 CameraX + Camera2Interop 实现
│   ├── render/                             # OpenGL ES 3.0 OES + 3D LUT + 峰值对焦 + 斑马纹着色器
│   ├── filter/                             # CubeLutParser 三线性插值解析器与 FilterEngineImpl
│   ├── image/ImageProcessEngine.kt         # 高清照片曲线 + HSL + 3D LUT + 相框水印全管线引擎
│   └── metadata/MetadataEngine.kt          # EXIF 拍摄参数读写与隐私清理引擎
├── domain/
│   └── calculator/FieldCalculators.kt      # NOAA 黄金/蓝调时刻、月相、景深超焦距、等效焦段与 ND 计算
├── data/
│   ├── local/                              # Room 数据库 (filter / capture_record / edit_history / field_progress) + DataStore
│   ├── importer/                           # .cube / .json / .filterpack / OPHOTO1 口令 / 社区预设安全导入器
│   └── repository/                         # 12 款原创预设库、摄影现场助手完整场景图谱与仓库层
├── service/
│   └── MasterOverlayService.kt             # 系统相机上方可拖拽多形态大师参数半透明悬浮窗服务
└── ui/
    ├── theme/                              # v2 令牌（OphotoV2.kt）、30 枚线性图标、共用控件
    ├── navigation/OphotoAppShell.kt        # v2 根导航：取景器 → 图库 / 设置 / 调色库 / 现场助手 / 暗房
    ├── camera/                             # 取景器 v2（CameraV2Chrome）、构图/水平仪/直方图叠层、水印绘制
    ├── gallery/                            # 图库 v2：AI 精选、日期分组、多选、全屏详情（新增）
    ├── filter/                             # 大师调色库、安全导入/导出、光学二维码分享与悬浮窗控制台
    ├── assistant/                          # 摄影现场助手（镜头卡/灯位雷达/天文光学计算器/清单话术）
    ├── editor/                             # 无损暗房编辑器（RGB 曲线/8色 HSL/裁剪遮罩/大师相框）
    └── settings/                           # 设置 v2 纸面页 + 高级设置（v1 全部选项）
```

## 快速构建与安装

### 1. Android 真机 APK 构建
环境要求：**JDK 17**、**Android SDK 35**。

```bash
# 运行全部 JUnit + Robolectric 单元测试、Android Lint 静态检查并构建 Debug APK
./gradlew testDebugUnitTest lintDebug assembleDebug

# 构建包含 Baseline Profile 的 Release APK（当前不启用 R8 压缩或资源收缩）
./gradlew assembleRelease
```

你也可以直接在 GitHub仓库 **Actions** 页面打开最新绿色工作流运行记录，下载构建产物 **`Ophoto-debug-apk`** 安装至 OPPO / 一加 / 真我或其他 Android 手机体验。

### CI 与正式发布门禁

- CI 运行 Robolectric/JUnit 单测、Debug/Release Lint、Debug APK、设备测试编译、Room schema 快照一致性检查，以及未压缩 Release APK 与 Baseline Profile 构建检查。
- Robolectric 的 `android-all` 运行时缓存于 `~/.m2/repository/org/robolectric`；精确缓存命中后，CI 以 `-Drobolectric.offline=true` 禁用运行时网络下载，冷缓存只允许预热时联网。
- 修改 `RELEASE_MANIFEST.json` 并推送到发布分支会触发 Release；工作流必须确认**同一提交**的 CI 已成功。手动触发也只能重试 manifest 对应版本，不能绕过 CI。
- stable 发布必须配置 `OPHOTO_RELEASE_KEYSTORE_B64`、`OPHOTO_RELEASE_STORE_PASSWORD`、`OPHOTO_RELEASE_KEY_ALIAS`、`OPHOTO_RELEASE_KEY_PASSWORD`。缺少任何正式签名配置都会失败，绝不会生成临时 keystore 发布。还需配置 `OPHOTO_RELEASE_TOKEN`（Contents Write + Workflows Write）；GitHub 内置 `GITHUB_TOKEN` 无法在修改工作流的提交上自动创建 Release tag。
- 已存在的 stable tag/Release 会被拒绝，不覆盖或替换已发资产。**v1.9.0 经维护者明确授权启用新的长期正式签名，与 v1.8.1 及更早版本签名不同，不能直接覆盖升级；请先备份数据、卸载旧版再安装。** 后续版本必须沿用这套正式证书；更换证书时必须显式设置仓库变量 `OPHOTO_RELEASE_BASELINE_CERT_SHA256`（64 位十六进制）作为新的证书安全基线，流程不会静默接受证书漂移。

### 2. 浏览器实时光学工作室预览（Web Companion）
无需 Android 编译环境即可在浏览器内体验实时 `.cube` 3D LUT 三线性插值、峰值对焦、斑马纹、悬浮窗参数联动、天文黄金时刻计算器与暗房曲线签注相框：

```bash
python3 -m http.server 8080 --directory docs/web-studio
```

---

## 合规与原创声明

1. 本项目所有 Kotlin / GLSL / HTML 代码、内置 12 款色彩预设与参数曲线、UI 图标与矢量图谱均为 **100% 洁净室（Clean-Room）原创实现**，采用 **MIT License** 开源。
2. 内置预设采用纯粹色彩与摄影场景描述性命名（如 `青绿胶片`、`琥珀暖阳`、`银盐纪实`），不包含任何受注册商标保护的胶片品牌名称或闭源第三方二进制资源。
3. 滤镜导入系统仅解析纯数据描述文件（`.cube` / `.json` / 静态预览图），严格拒绝任何可执行代码或脚本载荷。
