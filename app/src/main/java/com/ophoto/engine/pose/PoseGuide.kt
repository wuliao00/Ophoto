package com.ophoto.engine.pose

import com.ophoto.engine.scene.SmartScene

/**
 * 姿势引导 · Pose Guide
 *
 * 懒人模式的「辅助动作与构图」蒙版数据源，做法与华为「姿势辅助」一致：
 * 在取景画面上叠一个半透明的姿势剪影，模特照着摆、摄影师照着框。
 *
 * 设计约束：
 * - 纯 Kotlin、无 Android 依赖，可在 JVM 上完整测试；绘制在 ui/camera/PoseMaskOverlay。
 * - 坐标全部归一化到「设计画框」：画框按 3:4 竖构图，x ∈ 0..1 是画框宽度，
 *   y ∈ 0..1 是画框高度，原点在左上。屏幕比例不同时画框等比缩放并居中。
 * - 每个姿势只保留最能被认出的几条线（极简主义）：头是圆，躯干与四肢是折线。
 */
enum class PoseId(val label: String) {
    STAND_FRONT("站姿·正面"),
    STAND_SIDE("站姿·侧身"),
    LEAN_WALL("倚墙"),
    SIT_CHAIR("坐姿"),
    WALK("行走"),
    HALF_KNEEL("半跪"),
    HANDS_FACE("托腮"),
    HANDS_POCKET("插兜"),
    LOOK_BACK("回眸"),
    COUPLE("双人"),
    SILHOUETTE("剪影"),
    BACK_VIEW("背影"),
}

/** 设计画框内的归一化点。 */
data class PosePoint(val x: Float, val y: Float)

/** 一条轮廓折线。 */
data class PoseStroke(val points: List<PosePoint>)

/**
 * 一个姿势模板。
 *
 * @param strokes 轮廓折线。
 * @param headCenter 头部圆心；[headRadius] 为半径（占画框高度的比例）。
 * @param framingHint 给摄影师的取景提示。
 * @param modelHint 给模特的动作提示。
 * @param bodyTiltDegrees 躯干倾斜角（度），正数表示向右倾。
 * @param joints 模板的关节位置，供 [PoseFitter] 对齐到真人、[PoseCoach] 逐关节比较。
 *   坐标与 [strokes] 同为设计画框坐标，左右按屏幕方向命名（LEFT_* 在画面左侧）。
 *   没有标注的关节不会被要求。
 */
data class PoseTemplate(
    val id: PoseId,
    val strokes: List<PoseStroke>,
    val headCenter: PosePoint,
    val headRadius: Float,
    val framingHint: String,
    val modelHint: String,
    val bodyTiltDegrees: Float = 0f,
    val joints: Map<Joint, PosePoint> = emptyMap(),
)

object PoseGuide {

    /** 设计画框宽高比（3:4 竖构图）。 */
    val DESIGN_ASPECT: Float = 3f / 4f

    /** 按场景给出有序的推荐姿势。美食这类没有人的场景返回空列表。 */
    fun suggestForScene(scene: SmartScene): List<PoseId> = when (scene) {
        SmartScene.NIGHT, SmartScene.SUNSET -> listOf(
            PoseId.SILHOUETTE, PoseId.BACK_VIEW, PoseId.WALK, PoseId.LEAN_WALL,
        )
        SmartScene.BLUE_SKY, SmartScene.OVERCAST -> listOf(
            PoseId.LEAN_WALL, PoseId.HANDS_POCKET, PoseId.WALK, PoseId.STAND_SIDE,
        )
        SmartScene.FOOD -> emptyList()
        else -> listOf(
            PoseId.STAND_FRONT, PoseId.STAND_SIDE, PoseId.LEAN_WALL, PoseId.SIT_CHAIR,
            PoseId.HANDS_POCKET, PoseId.COUPLE, PoseId.WALK,
        )
    }

    /** 取模板。[mirror] 为 true 时左右翻转，用于前摄镜像取景或想换一边站。 */
    fun template(id: PoseId, mirror: Boolean = false): PoseTemplate {
        val base = TEMPLATES.getValue(id)
        if (!mirror) return base
        return base.copy(
            strokes = base.strokes.map { stroke ->
                PoseStroke(stroke.points.map { PosePoint(1f - it.x, it.y) })
            },
            headCenter = PosePoint(1f - base.headCenter.x, base.headCenter.y),
            bodyTiltDegrees = -base.bodyTiltDegrees,
            // 模板左右翻转后，关节在屏幕上的左右也随之互换
            joints = base.joints.entries.associate { (j, pt) ->
                PoseCoach.swap(j) to PosePoint(1f - pt.x, pt.y)
            },
        )
    }

    /** 按枚举顺序循环到下一个姿势。 */
    fun next(current: PoseId): PoseId =
        PoseId.entries[(current.ordinal + 1) % PoseId.entries.size]

    /** 按枚举顺序循环到上一个姿势。 */
    fun previous(current: PoseId): PoseId =
        PoseId.entries[(current.ordinal - 1 + PoseId.entries.size) % PoseId.entries.size]

    /** 是否是适合叠姿势蒙版的场景（画面里可能有人）。 */
    fun isPoseFriendly(scene: SmartScene): Boolean = suggestForScene(scene).isNotEmpty()

    private fun p(x: Float, y: Float) = PosePoint(x, y)
    private fun s(vararg pts: PosePoint) = PoseStroke(pts.toList())

    private val TEMPLATES: Map<PoseId, PoseTemplate> = mapOf(
        PoseId.STAND_FRONT to PoseTemplate(
            id = PoseId.STAND_FRONT,
            joints = mapOf(
                Joint.NOSE to p(0.5f, 0.12f),
                Joint.LEFT_SHOULDER to p(0.4f, 0.215f),
                Joint.RIGHT_SHOULDER to p(0.6f, 0.215f),
                Joint.LEFT_ELBOW to p(0.355f, 0.36f),
                Joint.RIGHT_ELBOW to p(0.635f, 0.36f),
                Joint.LEFT_WRIST to p(0.365f, 0.5f),
                Joint.RIGHT_WRIST to p(0.63f, 0.5f),
                Joint.LEFT_HIP to p(0.46f, 0.52f),
                Joint.RIGHT_HIP to p(0.54f, 0.52f),
                Joint.LEFT_KNEE to p(0.455f, 0.74f),
                Joint.RIGHT_KNEE to p(0.555f, 0.74f),
                Joint.LEFT_ANKLE to p(0.45f, 0.95f),
                Joint.RIGHT_ANKLE to p(0.55f, 0.95f),
            ),
            headCenter = p(0.5f, 0.11f), headRadius = 0.05f,
            strokes = listOf(
                // 颈
                s(p(0.5f, 0.16f), p(0.5f, 0.195f)),
                // 肩线
                s(p(0.40f, 0.215f), p(0.5f, 0.19f), p(0.60f, 0.215f)),
                // 躯干轮廓：左肩 → 左腰 → 胯 → 右腰 → 右肩
                s(p(0.40f, 0.215f), p(0.41f, 0.33f), p(0.43f, 0.52f), p(0.57f, 0.52f), p(0.59f, 0.33f), p(0.60f, 0.215f)),
                // 左手叉腰
                s(p(0.40f, 0.22f), p(0.355f, 0.36f), p(0.365f, 0.50f), p(0.42f, 0.54f)),
                // 右手自然下垂
                s(p(0.60f, 0.22f), p(0.635f, 0.36f), p(0.63f, 0.50f)),
                // 双腿
                s(p(0.46f, 0.52f), p(0.455f, 0.74f), p(0.45f, 0.95f)),
                s(p(0.54f, 0.52f), p(0.555f, 0.74f), p(0.55f, 0.95f)),
                // 双脚
                s(p(0.45f, 0.95f), p(0.42f, 0.955f)),
                s(p(0.55f, 0.95f), p(0.58f, 0.955f)),
            ),
            framingHint = "全身入画，头顶留一掌",
            modelHint = "双脚与肩同宽，重心放后脚",
        ),
        PoseId.STAND_SIDE to PoseTemplate(
            id = PoseId.STAND_SIDE,
            joints = mapOf(
                Joint.NOSE to p(0.52f, 0.12f),
                Joint.LEFT_SHOULDER to p(0.42f, 0.225f),
                Joint.RIGHT_SHOULDER to p(0.62f, 0.205f),
                Joint.LEFT_ELBOW to p(0.4f, 0.34f),
                Joint.RIGHT_ELBOW to p(0.6f, 0.36f),
                Joint.LEFT_WRIST to p(0.44f, 0.47f),
                Joint.RIGHT_WRIST to p(0.55f, 0.5f),
                Joint.LEFT_HIP to p(0.46f, 0.53f),
                Joint.RIGHT_HIP to p(0.55f, 0.52f),
                Joint.LEFT_KNEE to p(0.5f, 0.74f),
                Joint.RIGHT_KNEE to p(0.55f, 0.74f),
                Joint.LEFT_ANKLE to p(0.52f, 0.95f),
                Joint.RIGHT_ANKLE to p(0.545f, 0.95f),
            ),
            headCenter = p(0.52f, 0.11f), headRadius = 0.05f,
            strokes = listOf(
                // 颈
                s(p(0.52f, 0.16f), p(0.52f, 0.19f)),
                // 肩线：近肩低、远肩高
                s(p(0.42f, 0.225f), p(0.52f, 0.19f), p(0.62f, 0.205f)),
                // 脊柱：略呈 S 形
                s(p(0.52f, 0.19f), p(0.50f, 0.33f), p(0.485f, 0.52f)),
                // 胯
                s(p(0.43f, 0.53f), p(0.58f, 0.52f)),
                // 前臂垂在身前
                s(p(0.62f, 0.205f), p(0.60f, 0.36f), p(0.55f, 0.50f)),
                // 后臂
                s(p(0.42f, 0.225f), p(0.40f, 0.34f), p(0.44f, 0.47f)),
                // 双腿
                s(p(0.46f, 0.53f), p(0.50f, 0.74f), p(0.52f, 0.95f)),
                s(p(0.55f, 0.52f), p(0.55f, 0.74f), p(0.545f, 0.95f)),
                // 双脚
                s(p(0.52f, 0.95f), p(0.555f, 0.955f)),
                s(p(0.545f, 0.95f), p(0.515f, 0.955f)),
            ),
            framingHint = "人物放在三分线，看向画面留白处",
            modelHint = "身体侧转 45°，肩膀放松",
            bodyTiltDegrees = -3f,
        ),
        PoseId.LEAN_WALL to PoseTemplate(
            id = PoseId.LEAN_WALL,
            joints = mapOf(
                Joint.NOSE to p(0.44f, 0.12f),
                Joint.LEFT_SHOULDER to p(0.35f, 0.215f),
                Joint.RIGHT_SHOULDER to p(0.53f, 0.22f),
                Joint.LEFT_ELBOW to p(0.31f, 0.36f),
                Joint.RIGHT_ELBOW to p(0.63f, 0.14f),
                Joint.LEFT_WRIST to p(0.4f, 0.5f),
                Joint.RIGHT_WRIST to p(0.7f, 0.12f),
                Joint.LEFT_HIP to p(0.47f, 0.53f),
                Joint.RIGHT_HIP to p(0.53f, 0.52f),
                Joint.LEFT_KNEE to p(0.44f, 0.74f),
                Joint.RIGHT_KNEE to p(0.56f, 0.74f),
                Joint.LEFT_ANKLE to p(0.42f, 0.95f),
                Joint.RIGHT_ANKLE to p(0.6f, 0.95f),
            ),
            headCenter = p(0.44f, 0.11f), headRadius = 0.05f,
            strokes = listOf(
                // 墙面
                s(p(0.72f, 0f), p(0.72f, 1f)),
                // 颈
                s(p(0.44f, 0.16f), p(0.45f, 0.19f)),
                // 肩线
                s(p(0.35f, 0.215f), p(0.45f, 0.19f), p(0.53f, 0.22f)),
                // 躯干向墙倾斜
                s(p(0.45f, 0.19f), p(0.46f, 0.33f), p(0.50f, 0.52f)),
                // 手臂搭墙
                s(p(0.53f, 0.22f), p(0.63f, 0.14f), p(0.70f, 0.12f)),
                // 另一只手叉腰
                s(p(0.35f, 0.22f), p(0.31f, 0.36f), p(0.40f, 0.50f)),
                // 双腿交叉
                s(p(0.47f, 0.53f), p(0.44f, 0.74f), p(0.42f, 0.95f)),
                s(p(0.53f, 0.52f), p(0.56f, 0.74f), p(0.60f, 0.95f)),
                // 双脚
                s(p(0.42f, 0.95f), p(0.39f, 0.955f)),
                s(p(0.60f, 0.95f), p(0.63f, 0.955f)),
            ),
            framingHint = "人靠画面一侧，墙占另一侧",
            modelHint = "外侧肩膀靠墙，双腿交叉",
            bodyTiltDegrees = 8f,
        ),
        PoseId.SIT_CHAIR to PoseTemplate(
            id = PoseId.SIT_CHAIR,
            joints = mapOf(
                Joint.NOSE to p(0.5f, 0.18f),
                Joint.LEFT_SHOULDER to p(0.41f, 0.275f),
                Joint.RIGHT_SHOULDER to p(0.59f, 0.275f),
                Joint.LEFT_ELBOW to p(0.38f, 0.43f),
                Joint.RIGHT_ELBOW to p(0.62f, 0.43f),
                Joint.LEFT_WRIST to p(0.43f, 0.57f),
                Joint.RIGHT_WRIST to p(0.57f, 0.57f),
                Joint.LEFT_HIP to p(0.45f, 0.57f),
                Joint.RIGHT_HIP to p(0.55f, 0.57f),
                Joint.LEFT_KNEE to p(0.44f, 0.63f),
                Joint.RIGHT_KNEE to p(0.56f, 0.63f),
                Joint.LEFT_ANKLE to p(0.44f, 0.93f),
                Joint.RIGHT_ANKLE to p(0.56f, 0.93f),
            ),
            headCenter = p(0.5f, 0.17f), headRadius = 0.05f,
            strokes = listOf(
                // 颈
                s(p(0.5f, 0.22f), p(0.5f, 0.26f)),
                // 肩线
                s(p(0.41f, 0.275f), p(0.5f, 0.255f), p(0.59f, 0.275f)),
                // 躯干
                s(p(0.41f, 0.275f), p(0.42f, 0.43f), p(0.43f, 0.57f)),
                s(p(0.59f, 0.275f), p(0.58f, 0.43f), p(0.57f, 0.57f)),
                // 臀部 / 大腿
                s(p(0.43f, 0.57f), p(0.57f, 0.57f)),
                // 手臂搭在腿上
                s(p(0.41f, 0.28f), p(0.38f, 0.43f), p(0.43f, 0.57f)),
                s(p(0.59f, 0.28f), p(0.62f, 0.43f), p(0.57f, 0.57f)),
                // 座面
                s(p(0.36f, 0.63f), p(0.64f, 0.63f)),
                // 小腿
                s(p(0.45f, 0.57f), p(0.44f, 0.63f), p(0.44f, 0.79f), p(0.44f, 0.93f)),
                s(p(0.55f, 0.57f), p(0.56f, 0.63f), p(0.56f, 0.79f), p(0.56f, 0.93f)),
                // 双脚
                s(p(0.44f, 0.93f), p(0.41f, 0.935f)),
                s(p(0.56f, 0.93f), p(0.59f, 0.935f)),
            ),
            framingHint = "膝盖以下入画，留出座面空间",
            modelHint = "腰背挺直，双手搭在腿上",
        ),
        PoseId.WALK to PoseTemplate(
            id = PoseId.WALK,
            joints = mapOf(
                Joint.NOSE to p(0.5f, 0.12f),
                Joint.LEFT_SHOULDER to p(0.41f, 0.215f),
                Joint.RIGHT_SHOULDER to p(0.59f, 0.21f),
                Joint.LEFT_ELBOW to p(0.36f, 0.34f),
                Joint.RIGHT_ELBOW to p(0.64f, 0.33f),
                Joint.LEFT_WRIST to p(0.39f, 0.46f),
                Joint.RIGHT_WRIST to p(0.61f, 0.45f),
                Joint.LEFT_HIP to p(0.47f, 0.53f),
                Joint.RIGHT_HIP to p(0.53f, 0.52f),
                Joint.LEFT_KNEE to p(0.42f, 0.72f),
                Joint.RIGHT_KNEE to p(0.57f, 0.72f),
                Joint.LEFT_ANKLE to p(0.38f, 0.9f),
                Joint.RIGHT_ANKLE to p(0.63f, 0.88f),
            ),
            headCenter = p(0.5f, 0.11f), headRadius = 0.05f,
            strokes = listOf(
                // 颈
                s(p(0.5f, 0.16f), p(0.5f, 0.19f)),
                // 肩线
                s(p(0.41f, 0.215f), p(0.5f, 0.19f), p(0.59f, 0.21f)),
                // 脊柱
                s(p(0.5f, 0.19f), p(0.49f, 0.33f), p(0.50f, 0.52f)),
                // 胯
                s(p(0.44f, 0.53f), p(0.56f, 0.52f)),
                // 双臂一前一后摆动
                s(p(0.41f, 0.22f), p(0.36f, 0.34f), p(0.39f, 0.46f)),
                s(p(0.59f, 0.21f), p(0.64f, 0.33f), p(0.61f, 0.45f)),
                // 迈步：前腿
                s(p(0.47f, 0.53f), p(0.42f, 0.72f), p(0.38f, 0.90f)),
                // 后腿
                s(p(0.53f, 0.52f), p(0.57f, 0.72f), p(0.63f, 0.88f)),
                // 双脚
                s(p(0.38f, 0.90f), p(0.35f, 0.905f)),
                s(p(0.63f, 0.88f), p(0.66f, 0.875f)),
            ),
            framingHint = "行进方向留白，连拍抓自然",
            modelHint = "自然迈步，不要看镜头",
            bodyTiltDegrees = -2f,
        ),
        PoseId.HALF_KNEEL to PoseTemplate(
            id = PoseId.HALF_KNEEL,
            joints = mapOf(
                Joint.NOSE to p(0.5f, 0.31f),
                Joint.LEFT_SHOULDER to p(0.41f, 0.41f),
                Joint.RIGHT_SHOULDER to p(0.59f, 0.41f),
                Joint.LEFT_ELBOW to p(0.37f, 0.56f),
                Joint.RIGHT_ELBOW to p(0.62f, 0.56f),
                Joint.LEFT_WRIST to p(0.4f, 0.77f),
                Joint.RIGHT_WRIST to p(0.58f, 0.68f),
                Joint.LEFT_HIP to p(0.44f, 0.68f),
                Joint.RIGHT_HIP to p(0.56f, 0.68f),
                Joint.LEFT_KNEE to p(0.4f, 0.78f),
                Joint.RIGHT_KNEE to p(0.58f, 0.82f),
                Joint.LEFT_ANKLE to p(0.4f, 0.93f),
                Joint.RIGHT_ANKLE to p(0.6f, 0.93f),
            ),
            headCenter = p(0.5f, 0.30f), headRadius = 0.05f,
            strokes = listOf(
                // 颈
                s(p(0.5f, 0.35f), p(0.5f, 0.39f)),
                // 肩线
                s(p(0.41f, 0.41f), p(0.5f, 0.385f), p(0.59f, 0.41f)),
                // 躯干
                s(p(0.42f, 0.41f), p(0.43f, 0.56f), p(0.44f, 0.68f)),
                s(p(0.58f, 0.41f), p(0.57f, 0.56f), p(0.56f, 0.68f)),
                // 胯
                s(p(0.44f, 0.68f), p(0.56f, 0.68f)),
                // 手臂搭在前膝
                s(p(0.41f, 0.41f), p(0.37f, 0.56f), p(0.40f, 0.77f)),
                // 另一只手撑在胯上
                s(p(0.59f, 0.41f), p(0.62f, 0.56f), p(0.58f, 0.68f)),
                // 前腿：脚掌踩地
                s(p(0.46f, 0.68f), p(0.40f, 0.78f), p(0.40f, 0.93f)),
                s(p(0.40f, 0.93f), p(0.35f, 0.935f)),
                // 后腿：膝盖着地
                s(p(0.55f, 0.68f), p(0.58f, 0.82f), p(0.60f, 0.93f)),
                s(p(0.60f, 0.93f), p(0.70f, 0.93f)),
                // 地面
                s(p(0.25f, 0.935f), p(0.78f, 0.935f)),
            ),
            framingHint = "镜头放低到胸口高度",
            modelHint = "单膝着地，手肘搭在前膝",
        ),
        PoseId.HANDS_FACE to PoseTemplate(
            id = PoseId.HANDS_FACE,
            joints = mapOf(
                Joint.NOSE to p(0.5f, 0.15f),
                Joint.LEFT_SHOULDER to p(0.38f, 0.3f),
                Joint.RIGHT_SHOULDER to p(0.62f, 0.3f),
                Joint.LEFT_ELBOW to p(0.34f, 0.44f),
                Joint.RIGHT_ELBOW to p(0.615f, 0.33f),
                Joint.LEFT_WRIST to p(0.45f, 0.52f),
                Joint.RIGHT_WRIST to p(0.545f, 0.17f),
                Joint.LEFT_HIP to p(0.44f, 0.6f),
                Joint.RIGHT_HIP to p(0.56f, 0.6f),
            ),
            headCenter = p(0.5f, 0.14f), headRadius = 0.055f,
            strokes = listOf(
                // 颈
                s(p(0.5f, 0.195f), p(0.5f, 0.27f)),
                // 肩线
                s(p(0.38f, 0.30f), p(0.5f, 0.275f), p(0.62f, 0.30f)),
                // 手背托腮
                s(p(0.545f, 0.17f), p(0.575f, 0.21f)),
                // 前臂竖起
                s(p(0.575f, 0.21f), p(0.615f, 0.33f)),
                // 上臂
                s(p(0.615f, 0.33f), p(0.62f, 0.30f)),
                // 另一只手臂搭在身前
                s(p(0.38f, 0.30f), p(0.34f, 0.44f), p(0.45f, 0.52f)),
                // 躯干
                s(p(0.40f, 0.30f), p(0.42f, 0.45f), p(0.43f, 0.60f)),
                s(p(0.60f, 0.30f), p(0.58f, 0.45f), p(0.57f, 0.60f)),
                // 腰线（半身构图）
                s(p(0.43f, 0.60f), p(0.57f, 0.60f)),
            ),
            framingHint = "半身特写，眼睛落在上三分线",
            modelHint = "手背轻托下巴，肩膀微微前倾",
        ),
        PoseId.HANDS_POCKET to PoseTemplate(
            id = PoseId.HANDS_POCKET,
            joints = mapOf(
                Joint.NOSE to p(0.5f, 0.12f),
                Joint.LEFT_SHOULDER to p(0.4f, 0.215f),
                Joint.RIGHT_SHOULDER to p(0.6f, 0.215f),
                Joint.LEFT_ELBOW to p(0.35f, 0.35f),
                Joint.RIGHT_ELBOW to p(0.65f, 0.35f),
                Joint.LEFT_WRIST to p(0.44f, 0.5f),
                Joint.RIGHT_WRIST to p(0.56f, 0.5f),
                Joint.LEFT_HIP to p(0.46f, 0.52f),
                Joint.RIGHT_HIP to p(0.54f, 0.52f),
                Joint.LEFT_KNEE to p(0.45f, 0.74f),
                Joint.RIGHT_KNEE to p(0.565f, 0.74f),
                Joint.LEFT_ANKLE to p(0.45f, 0.95f),
                Joint.RIGHT_ANKLE to p(0.58f, 0.95f),
            ),
            headCenter = p(0.5f, 0.11f), headRadius = 0.05f,
            strokes = listOf(
                // 颈
                s(p(0.5f, 0.16f), p(0.5f, 0.195f)),
                // 肩线
                s(p(0.40f, 0.215f), p(0.5f, 0.19f), p(0.60f, 0.215f)),
                // 躯干
                s(p(0.40f, 0.215f), p(0.41f, 0.33f), p(0.43f, 0.52f), p(0.57f, 0.52f), p(0.59f, 0.33f), p(0.60f, 0.215f)),
                // 双手插兜
                s(p(0.40f, 0.22f), p(0.35f, 0.35f), p(0.40f, 0.47f), p(0.44f, 0.50f)),
                s(p(0.60f, 0.22f), p(0.65f, 0.35f), p(0.60f, 0.47f), p(0.56f, 0.50f)),
                // 重心落在一条腿
                s(p(0.46f, 0.52f), p(0.45f, 0.74f), p(0.45f, 0.95f)),
                s(p(0.54f, 0.52f), p(0.565f, 0.74f), p(0.58f, 0.95f)),
                // 双脚
                s(p(0.45f, 0.95f), p(0.42f, 0.955f)),
                s(p(0.58f, 0.95f), p(0.61f, 0.955f)),
            ),
            framingHint = "全身，脚不要贴画面底边",
            modelHint = "双手插兜，胯部偏向一侧",
            bodyTiltDegrees = 2f,
        ),
        PoseId.LOOK_BACK to PoseTemplate(
            id = PoseId.LOOK_BACK,
            joints = mapOf(
                Joint.NOSE to p(0.47f, 0.125f),
                Joint.LEFT_SHOULDER to p(0.38f, 0.215f),
                Joint.RIGHT_SHOULDER to p(0.62f, 0.22f),
                Joint.LEFT_ELBOW to p(0.34f, 0.36f),
                Joint.RIGHT_ELBOW to p(0.66f, 0.26f),
                Joint.LEFT_WRIST to p(0.35f, 0.5f),
                Joint.RIGHT_WRIST to p(0.58f, 0.16f),
                Joint.LEFT_HIP to p(0.46f, 0.52f),
                Joint.RIGHT_HIP to p(0.54f, 0.52f),
                Joint.LEFT_KNEE to p(0.45f, 0.74f),
                Joint.RIGHT_KNEE to p(0.55f, 0.74f),
                Joint.LEFT_ANKLE to p(0.44f, 0.95f),
                Joint.RIGHT_ANKLE to p(0.56f, 0.95f),
            ),
            headCenter = p(0.47f, 0.115f), headRadius = 0.05f,
            strokes = listOf(
                // 颈（头转向一侧）
                s(p(0.48f, 0.165f), p(0.50f, 0.19f)),
                // 肩线（背对镜头）
                s(p(0.38f, 0.215f), p(0.50f, 0.19f), p(0.62f, 0.22f)),
                // 背部
                s(p(0.40f, 0.22f), p(0.42f, 0.36f), p(0.43f, 0.52f)),
                s(p(0.60f, 0.22f), p(0.58f, 0.36f), p(0.57f, 0.52f)),
                // 一只手抬到发际
                s(p(0.60f, 0.22f), p(0.66f, 0.26f), p(0.58f, 0.16f)),
                // 另一只手自然下垂
                s(p(0.38f, 0.22f), p(0.34f, 0.36f), p(0.35f, 0.50f)),
                // 双腿
                s(p(0.46f, 0.52f), p(0.45f, 0.74f), p(0.44f, 0.95f)),
                s(p(0.54f, 0.52f), p(0.55f, 0.74f), p(0.56f, 0.95f)),
                // 双脚
                s(p(0.44f, 0.95f), p(0.41f, 0.955f)),
                s(p(0.56f, 0.95f), p(0.59f, 0.955f)),
            ),
            framingHint = "背影占主体，脸从肩侧露出",
            modelHint = "背对镜头，肩转向一侧回头看",
            bodyTiltDegrees = -5f,
        ),
        PoseId.COUPLE to PoseTemplate(
            id = PoseId.COUPLE,
            joints = mapOf(
                Joint.NOSE to p(0.4f, 0.13f),
                Joint.LEFT_SHOULDER to p(0.33f, 0.215f),
                Joint.RIGHT_SHOULDER to p(0.47f, 0.22f),
                Joint.LEFT_ELBOW to p(0.31f, 0.37f),
                Joint.RIGHT_ELBOW to p(0.55f, 0.33f),
                Joint.LEFT_WRIST to p(0.31f, 0.5f),
                Joint.RIGHT_WRIST to p(0.58f, 0.5f),
                Joint.LEFT_HIP to p(0.395f, 0.52f),
                Joint.RIGHT_HIP to p(0.405f, 0.52f),
                Joint.LEFT_KNEE to p(0.385f, 0.74f),
                Joint.RIGHT_KNEE to p(0.415f, 0.74f),
                Joint.LEFT_ANKLE to p(0.375f, 0.95f),
                Joint.RIGHT_ANKLE to p(0.425f, 0.95f),
            ),
            headCenter = p(0.40f, 0.12f), headRadius = 0.045f,
            strokes = listOf(
                // A（高个）
                s(p(0.33f, 0.215f), p(0.40f, 0.19f), p(0.47f, 0.22f)),
                s(p(0.36f, 0.22f), p(0.37f, 0.36f), p(0.38f, 0.52f)),
                s(p(0.44f, 0.22f), p(0.43f, 0.36f), p(0.42f, 0.52f)),
                // A 的手搭在 B 腰上
                s(p(0.47f, 0.22f), p(0.55f, 0.33f), p(0.58f, 0.50f)),
                s(p(0.33f, 0.22f), p(0.30f, 0.36f), p(0.31f, 0.50f)),
                s(p(0.395f, 0.52f), p(0.385f, 0.74f), p(0.375f, 0.95f)),
                s(p(0.405f, 0.52f), p(0.415f, 0.74f), p(0.425f, 0.95f)),
                s(p(0.375f, 0.95f), p(0.35f, 0.955f)),
                s(p(0.425f, 0.95f), p(0.45f, 0.955f)),
                // B（略矮）
                s(p(0.54f, 0.23f), p(0.60f, 0.205f), p(0.66f, 0.23f)),
                s(p(0.56f, 0.23f), p(0.57f, 0.37f), p(0.58f, 0.53f)),
                s(p(0.64f, 0.23f), p(0.63f, 0.37f), p(0.62f, 0.53f)),
                // B 的手搭在 A 腰上
                s(p(0.54f, 0.23f), p(0.47f, 0.34f), p(0.44f, 0.50f)),
                s(p(0.66f, 0.23f), p(0.69f, 0.36f), p(0.68f, 0.50f)),
                s(p(0.59f, 0.53f), p(0.585f, 0.74f), p(0.58f, 0.95f)),
                s(p(0.61f, 0.53f), p(0.615f, 0.74f), p(0.62f, 0.95f)),
                s(p(0.58f, 0.95f), p(0.555f, 0.955f)),
                s(p(0.62f, 0.95f), p(0.645f, 0.955f)),
            ),
            framingHint = "两人头顶留白一致，脚同一条线",
            modelHint = "两人相互搭腰，头微微靠向对方",
        ),
        PoseId.SILHOUETTE to PoseTemplate(
            id = PoseId.SILHOUETTE,
            joints = mapOf(
                Joint.NOSE to p(0.5f, 0.11f),
                Joint.LEFT_SHOULDER to p(0.41f, 0.21f),
                Joint.RIGHT_SHOULDER to p(0.59f, 0.21f),
                Joint.LEFT_ELBOW to p(0.33f, 0.33f),
                Joint.RIGHT_ELBOW to p(0.67f, 0.33f),
                Joint.LEFT_WRIST to p(0.28f, 0.45f),
                Joint.RIGHT_WRIST to p(0.72f, 0.45f),
                Joint.LEFT_HIP to p(0.45f, 0.52f),
                Joint.RIGHT_HIP to p(0.55f, 0.52f),
                Joint.LEFT_KNEE to p(0.41f, 0.74f),
                Joint.RIGHT_KNEE to p(0.59f, 0.74f),
                Joint.LEFT_ANKLE to p(0.38f, 0.95f),
                Joint.RIGHT_ANKLE to p(0.62f, 0.95f),
            ),
            headCenter = p(0.5f, 0.10f), headRadius = 0.05f,
            strokes = listOf(
                // 颈
                s(p(0.5f, 0.15f), p(0.5f, 0.18f)),
                // 肩线
                s(p(0.41f, 0.21f), p(0.5f, 0.185f), p(0.59f, 0.21f)),
                // 躯干
                s(p(0.5f, 0.185f), p(0.5f, 0.33f), p(0.5f, 0.52f)),
                s(p(0.44f, 0.52f), p(0.56f, 0.52f)),
                // 双臂微微张开
                s(p(0.41f, 0.21f), p(0.33f, 0.33f), p(0.28f, 0.45f)),
                s(p(0.59f, 0.21f), p(0.67f, 0.33f), p(0.72f, 0.45f)),
                // 双腿分开站
                s(p(0.45f, 0.52f), p(0.41f, 0.74f), p(0.38f, 0.95f)),
                s(p(0.55f, 0.52f), p(0.59f, 0.74f), p(0.62f, 0.95f)),
                // 双脚
                s(p(0.38f, 0.95f), p(0.34f, 0.955f)),
                s(p(0.62f, 0.95f), p(0.66f, 0.955f)),
            ),
            framingHint = "逆光站位，人在亮背景前成剪影",
            modelHint = "四肢舒展，轮廓越清晰越好",
        ),
        PoseId.BACK_VIEW to PoseTemplate(
            id = PoseId.BACK_VIEW,
            joints = mapOf(
                Joint.NOSE to p(0.5f, 0.12f),
                Joint.LEFT_SHOULDER to p(0.4f, 0.215f),
                Joint.RIGHT_SHOULDER to p(0.6f, 0.215f),
                Joint.LEFT_ELBOW to p(0.36f, 0.36f),
                Joint.RIGHT_ELBOW to p(0.68f, 0.14f),
                Joint.LEFT_WRIST to p(0.36f, 0.5f),
                Joint.RIGHT_WRIST to p(0.7f, 0.06f),
                Joint.LEFT_HIP to p(0.46f, 0.52f),
                Joint.RIGHT_HIP to p(0.54f, 0.52f),
                Joint.LEFT_KNEE to p(0.455f, 0.74f),
                Joint.RIGHT_KNEE to p(0.555f, 0.74f),
                Joint.LEFT_ANKLE to p(0.45f, 0.95f),
                Joint.RIGHT_ANKLE to p(0.55f, 0.95f),
            ),
            headCenter = p(0.5f, 0.11f), headRadius = 0.05f,
            strokes = listOf(
                // 颈
                s(p(0.5f, 0.16f), p(0.5f, 0.195f)),
                // 肩线
                s(p(0.40f, 0.215f), p(0.5f, 0.19f), p(0.60f, 0.215f)),
                // 背部
                s(p(0.41f, 0.22f), p(0.42f, 0.36f), p(0.43f, 0.52f)),
                s(p(0.59f, 0.22f), p(0.58f, 0.36f), p(0.57f, 0.52f)),
                // 左手自然下垂
                s(p(0.40f, 0.22f), p(0.36f, 0.36f), p(0.36f, 0.50f)),
                // 右手举起挥别
                s(p(0.60f, 0.22f), p(0.68f, 0.14f), p(0.70f, 0.06f)),
                // 双腿
                s(p(0.46f, 0.52f), p(0.455f, 0.74f), p(0.45f, 0.95f)),
                s(p(0.54f, 0.52f), p(0.555f, 0.74f), p(0.55f, 0.95f)),
                // 双脚
                s(p(0.45f, 0.95f), p(0.42f, 0.955f)),
                s(p(0.55f, 0.95f), p(0.58f, 0.955f)),
            ),
            framingHint = "人放在画面正中偏下，前方留出远方",
            modelHint = "背对镜头，向前走或举手挥别",
        ),
    )
}
