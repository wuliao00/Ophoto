package com.ophoto.ui.camera

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.ophoto.engine.pose.Joint
import com.ophoto.engine.pose.PoseCoachController
import com.ophoto.engine.pose.PosePoint
import com.ophoto.engine.pose.PoseTemplate
import com.ophoto.ui.theme.BrassGold

/**
 * 贴合式姿势蒙版 · PoseTrackingOverlay
 *
 * 与 [PoseMaskOverlay] 的区别：静态版把剪影钉在画面正中的 3:4 画框里；
 * 这一层把模板**套到画面里那个真人身上**——肩线中点定位置、肩宽定缩放、肩线倾角定旋转，
 * 模特走到哪、离镜头多远，轮廓就跟到哪、缩放到哪。
 *
 * 画面上同时画四样东西：
 * 1. **目标轮廓**：模板的线条，经对齐变换搬到真人所在处；
 * 2. **真人骨骼**：检测到的关节连成细线，让摄影师看得出「模型看到的是谁」；
 * 3. **进度弧**：头部上方一道弧，随贴合度从白变金、从短到长；
 * 4. **纠正点**：偏差最大的关节上的金色小圆，直接指出「这里要动」。
 *
 * 坐标约定：所有点都是「归一化画面坐标」（x、y ∈ 0..1，原点左上），与对齐变换一致；
 * 取景画面铺满整个叠层，所以直接乘以叠层的宽、高即可。
 *
 * 遵循四大设计原则：
 * - Clarity：轮廓、骨骼、进度弧、纠正点各有唯一的颜色含义，不叠加装饰。
 * - Deference：线条细、填充极淡，取景内容始终是主角；这一层不拦截任何触摸。
 * - Depth：轮廓下方铺一层更宽更淡的光晕，让它浮在画面之上；贴合度变化有过渡。
 * - 极简主义：只画模板标注过的关节，检测不到的部位不画，不补全、不猜测。
 */
@Composable
fun PoseTrackingOverlay(
    template: PoseTemplate,
    tracking: PoseCoachController.Tracking?,
    modifier: Modifier = Modifier,
) {
    val current = tracking ?: return
    // 贴合度变化做短过渡：检测每 400 毫秒出一帧，直接跳变会显得卡顿
    val progress by animateFloatAsState(
        targetValue = current.verdict.score.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 240),
        label = "poseFitProgress",
    )
    val matched = current.verdict.matched
    val matchGlow by animateFloatAsState(
        targetValue = if (matched) 1f else 0f,
        animationSpec = tween(durationMillis = if (matched) 180 else 320),
        label = "poseMatchGlow",
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val fit = current.fit

        fun at(p: PosePoint) = Offset(p.x * w, p.y * h)

        val stroke = 2.dp.toPx()
        val thin = 1.4.dp.toPx()
        val glowStroke = 7.dp.toPx()
        // 贴合度越高，轮廓越偏向强调色
        val guideColor = lerp(Color.White.copy(alpha = 0.55f), BrassGold.copy(alpha = 0.95f), progress)
        val glowColor = BrassGold.copy(alpha = 0.10f + 0.16f * matchGlow)
        val headColor = BrassGold.copy(alpha = 0.55f + 0.40f * matchGlow)
        // 真人骨骼是参照，比目标轮廓更淡（Deference）
        val bodyColor = Color.White.copy(alpha = 0.30f)

        // ── 1. 真人骨骼 ───────────────────────────────────────────────
        val body = current.body
        val bones = Path()
        BODY_BONES.forEach { (a, b) ->
            val pa = body.joint(a)
            val pb = body.joint(b)
            if (pa == null || pb == null) return@forEach
            bones.moveTo(pa.x * w, pa.y * h)
            bones.lineTo(pb.x * w, pb.y * h)
        }
        drawPath(bones, bodyColor, style = Stroke(width = thin, cap = StrokeCap.Round))

        // ── 2. 目标轮廓：模板搬到真人身上 ──────────────────────────────
        val guide = Path()
        template.strokes.forEach { line ->
            val pts = line.points
            if (pts.size < 2) return@forEach
            val head = fit.map(pts[0])
            guide.moveTo(head.x * w, head.y * h)
            for (i in 1 until pts.size) {
                val p = fit.map(pts[i])
                guide.lineTo(p.x * w, p.y * h)
            }
        }
        // Depth：先铺光晕，再画细线
        drawPath(guide, glowColor, style = Stroke(width = glowStroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(guide, guideColor, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))

        // ── 3. 头部与进度弧 ───────────────────────────────────────────
        val headCenter = at(fit.map(template.headCenter))
        // 模板坐标以「画面高」为单位；与对齐变换的纵向比例一致
        val headRadius = (template.headRadius * h * fit.scale).coerceIn(3f, h / 2f)
        drawCircle(
            color = Color.White.copy(alpha = 0.04f + 0.08f * matchGlow),
            radius = headRadius,
            center = headCenter,
        )
        drawCircle(
            color = headColor,
            radius = headRadius,
            center = headCenter,
            style = Stroke(width = stroke),
        )
        // 进度弧：从正上方起，顺时针走过「贴合度 × 一整圈」；达标时变实线并加粗
        val arcRect = Rect(
            left = headCenter.x - headRadius - 5.dp.toPx(),
            top = headCenter.y - headRadius - 5.dp.toPx(),
            right = headCenter.x + headRadius + 5.dp.toPx(),
            bottom = headCenter.y + headRadius + 5.dp.toPx(),
        )
        val arcSweep = 360f * progress
        if (arcSweep > 1f) {
            drawArc(
                color = BrassGold.copy(alpha = 0.55f + 0.40f * matchGlow),
                startAngle = -90f,
                sweepAngle = arcSweep,
                useCenter = false,
                topLeft = arcRect.topLeft,
                size = arcRect.size,
                style = Stroke(width = if (matched) 3.dp.toPx() else 2.dp.toPx(), cap = StrokeCap.Round),
            )
        }

        // ── 4. 纠正点：偏差最大的关节 ─────────────────────────────────
        current.verdict.deltas.take(2).forEach { delta ->
            val p = body.joint(delta.joint) ?: return@forEach
            drawCircle(
                color = BrassGold.copy(alpha = 0.85f),
                radius = 4.dp.toPx(),
                center = Offset(p.x * w, p.y * h),
            )
        }
    }
}

/** 人体骨骼连线：只连躯干与四肢的主干，不画面部细点。 */
private val BODY_BONES: List<Pair<Joint, Joint>> = listOf(
    Joint.LEFT_SHOULDER to Joint.RIGHT_SHOULDER,
    Joint.LEFT_SHOULDER to Joint.LEFT_ELBOW,
    Joint.LEFT_ELBOW to Joint.LEFT_WRIST,
    Joint.RIGHT_SHOULDER to Joint.RIGHT_ELBOW,
    Joint.RIGHT_ELBOW to Joint.RIGHT_WRIST,
    Joint.LEFT_SHOULDER to Joint.LEFT_HIP,
    Joint.RIGHT_SHOULDER to Joint.RIGHT_HIP,
    Joint.LEFT_HIP to Joint.RIGHT_HIP,
    Joint.LEFT_HIP to Joint.LEFT_KNEE,
    Joint.LEFT_KNEE to Joint.LEFT_ANKLE,
    Joint.RIGHT_HIP to Joint.RIGHT_KNEE,
    Joint.RIGHT_KNEE to Joint.RIGHT_ANKLE,
)
