package com.ophoto.engine.scene

import com.ophoto.engine.pose.BodyPose
import kotlin.math.abs

/**
 * 焦段建议 · FocalAdvisor
 *
 * 「按内容切焦段」的大脑：看一眼识别到的场景与画面里的人，给出该用哪一段焦距。
 *
 * 这一层是纯规则、纯 Kotlin，不含任何相机调用，可在 JVM 上完整测试。
 * 真正切换镜头由界面层调用现有的 ICameraEngine.setZoomRatio。
 *
 * 为什么用「肩宽」判断远近：
 * 人在画面里的肩宽与离镜头的距离成反比，比人脸框更稳定（侧脸、低头时人脸框会漂），
 * 而姿势检测已经在算这组数据，拿来即用。
 *
 * 焦段以「等效 35mm」表达，再用设备基准焦距换算成变焦倍率：
 * 不同手机的主摄基准不同，直接说「2 倍」在别的机器上可能是另一个视角。
 *
 * 想不到该用什么就不给建议（返回 null）——乱换焦段比不换更烦人。
 */
object FocalAdvisor {

    /** 一次建议。 */
    data class Advice(
        /** 推荐的等效焦距（35mm 全画幅口径，毫米）。 */
        val equivalentMm: Int,
        /** 推荐的焦段名称，例如「人像」「超广角」。 */
        val label: String,
        /** 给界面用的一句话，说明为什么推荐这段。 */
        val reason: String,
    )

    /** 超广角等效焦距（毫米）。 */
    const val ULTRA_WIDE_MM: Int = 14

    /** 人像 / 特写等效焦距（毫米）。 */
    const val PORTRAIT_MM: Int = 50

    /** 肩宽超过这个值：人离镜头很近，已经是特写构图。 */
    const val SHOULDER_CLOSE: Float = 0.45f

    /** 取景建议的阈值：肩宽小于这个值，提示摄影师走近。 */
    const val SHOULDER_FAR: Float = 0.08f

    /**
     * 按场景与人物给建议。
     *
     * 规则按下面的顺序判定，命中即返回：
     * 1. 人离镜头很近（肩宽 ≥ [SHOULDER_CLOSE]）→ 人像焦段，减少广角把面部拍变形；
     * 2. 人像场景且画面里有人 → 人像焦段，背景更干净；
     * 3. 风景类场景（蓝天 / 日落 / 绿植）→ 超广角，收进更多画面；
     * 4. 美食 → 人像焦段贴近拍，虚化更好；
     * 5. 其它情况不干预。
     *
     * 「人离得很远」故意不处理：这时硬拉长焦会把人和背景压平、还吃防抖，
     * 应该由摄影师走近，[tooFarHint] 只负责提醒。
     *
     * @param scene 当前稳定的场景。
     * @param body 画面里检测到的人；画面里没人时为 null。
     * @return 建议；当前内容不需要换焦段时返回 null（保持用户现在的变焦）。
     */
    fun recommend(scene: SmartScene, body: BodyPose?): Advice? {
        val shoulder = body?.shoulderWidth ?: 0f
        val hasPerson = shoulder > 0f

        if (hasPerson && shoulder >= SHOULDER_CLOSE) {
            return Advice(PORTRAIT_MM, "人像", "近距离拍人，换到 50mm 面部更自然")
        }
        if (hasPerson && scene == SmartScene.PORTRAIT) {
            return Advice(PORTRAIT_MM, "人像", "拍人像用 50mm，背景更干净")
        }
        if (scene == SmartScene.BLUE_SKY || scene == SmartScene.SUNSET || scene == SmartScene.GREENERY) {
            return Advice(ULTRA_WIDE_MM, "超广角", "风景用超广角，画面更开阔")
        }
        if (scene == SmartScene.FOOD) {
            return Advice(PORTRAIT_MM, "人像", "美食用 50mm 贴近拍，虚化更好")
        }
        return null
    }

    /**
     * 模特离得太远时的提醒；不够远时返回 null。
     * 与 [recommend] 分开：这是取景建议，不是换焦段。
     */
    fun tooFarHint(body: BodyPose?): String? {
        val shoulder = body?.shoulderWidth ?: 0f
        if (shoulder > 0f && shoulder < SHOULDER_FAR) return "模特有点远，靠近一点拍更好"
        return null
    }

    /**
     * 把等效焦距换算成变焦倍率：推荐焦距 ÷ 当前镜头的基准等效焦距。
     * 基准非法（≤ 0）时按 24mm 估算。
     */
    fun zoomRatioFor(equivalentMm: Int, baseEquivalentMm: Int): Float {
        val base = if (baseEquivalentMm > 0) baseEquivalentMm.toFloat() else 24f
        return (equivalentMm.toFloat() / base).coerceIn(0.5f, 10f)
    }

    /** 两段焦距是否算「同一段」（相差不到 10%）。 */
    fun isSameFocal(a: Int, b: Int): Boolean {
        val tolerance = (maxOf(a, b) * 0.10f).toInt()
        return abs(a - b) <= tolerance
    }
}
