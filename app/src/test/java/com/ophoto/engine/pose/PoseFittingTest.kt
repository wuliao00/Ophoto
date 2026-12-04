package com.ophoto.engine.pose

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * 贴合式姿势引导：对齐与评分的自洽性。
 *
 * 这些测试只验证几何是否正确，不代表真机上的检测效果；
 * 检测抖动下的阈值需要在设备上微调。
 */
class PoseFittingTest {

    /** 把模板标注的关节原样当作「画面里检测到的人」。 */
    private fun bodyFrom(template: PoseTemplate): BodyPose =
        BodyPose(template.joints.mapValues { JointPoint(it.value.x, it.value.y, 1f) })

    private fun template(id: PoseId, mirror: Boolean = false) = PoseGuide.template(id, mirror)

    @Test fun everyTemplateHasBothShouldersAnnotated() {
        PoseId.entries.forEach { id ->
            val t = template(id)
            assertNotNull("$id LEFT_SHOULDER", t.joints[Joint.LEFT_SHOULDER])
            assertNotNull("$id RIGHT_SHOULDER", t.joints[Joint.RIGHT_SHOULDER])
            assertTrue("$id should annotate at least 5 joints", t.joints.size >= 5)
        }
    }

    @Test fun annotatedJointsStayInsideDesignBox() {
        PoseId.entries.forEach { id ->
            template(id).joints.forEach { (j, p) ->
                assertTrue("$id $j x=${p.x}", p.x in 0f..1f)
                assertTrue("$id $j y=${p.y}", p.y in 0f..1f)
            }
        }
    }

    /** 模板自己的骨骼就是最标准的姿势：对齐后必须满分达标。 */
    @Test fun templateMatchesItselfPerfectly() {
        PoseId.entries.forEach { id ->
            val t = template(id)
            val fit = PoseFitter.fit(t, bodyFrom(t))
            assertNotNull("$id should fit", fit)
            val verdict = PoseCoach.judge(t, fit!!, bodyFrom(t))
            assertEquals("$id score", 1f, verdict.score, 1e-4f)
            assertTrue("$id should match", verdict.matched)
            assertTrue("$id confident", verdict.confident)
            assertNull("$id should have no hint", verdict.hint)
            assertTrue("$id should have no deltas", verdict.deltas.isEmpty())
        }
    }

    /** 镜像后的模板同样自洽。 */
    @Test fun mirroredTemplateMatchesItself() {
        PoseId.entries.forEach { id ->
            val t = template(id, mirror = true)
            val fit = PoseFitter.fit(t, bodyFrom(t))
            assertNotNull("$id mirrored should fit", fit)
            val verdict = PoseCoach.judge(t, fit!!, bodyFrom(t))
            assertEquals("$id mirrored score", 1f, verdict.score, 1e-4f)
            assertTrue("$id mirrored", verdict.matched)
        }
    }

    /** 真人在画面里平移、放大后，模板必须跟着走到同一位置。 */
    @Test fun fitFollowsTranslatedAndScaledBody() {
        val t = template(PoseId.STAND_FRONT)
        val sx = 2.4f
        val ox = 0.18f
        val oy = -0.30f
        val scaled = BodyPose(t.joints.mapValues { (_, p) -> JointPoint(p.x * sx + ox, p.y * sx + oy, 1f) })
        val fit = PoseFitter.fit(t, scaled)
        assertNotNull(fit)
        assertEquals(sx, fit!!.scale, 1e-3f)
        val mapped = fit.map(t.joints.getValue(Joint.NOSE))
        val actual = scaled.joints.getValue(Joint.NOSE)
        assertEquals(actual.x, mapped.x, 1e-3f)
        assertEquals(actual.y, mapped.y, 1e-3f)
        val verdict = PoseCoach.judge(t, fit, scaled)
        assertEquals(1f, verdict.score, 1e-3f)
        assertTrue(verdict.matched)
    }

    /** 真人整体倾斜时，模板跟着转同样的角度。 */
    @Test fun fitFollowsRotatedBody() {
        val t = template(PoseId.STAND_FRONT)
        val angle = Math.toRadians(18.0).toFloat()
        val cos = kotlin.math.cos(angle.toDouble()).toFloat()
        val sin = kotlin.math.sin(angle.toDouble()).toFloat()
        fun rot(p: PosePoint): JointPoint {
            val x = p.x - 0.5f
            val y = p.y - 0.5f
            return JointPoint(0.5f + x * cos - y * sin, 0.5f + x * sin + y * cos, 1f)
        }
        val rotated = BodyPose(t.joints.mapValues { (_, p) -> rot(p) })
        val fit = PoseFitter.fit(t, rotated)
        assertNotNull(fit)
        assertEquals(angle, fit!!.rotation, 1e-3f)
        val verdict = PoseCoach.judge(t, fit, rotated)
        assertEquals(1f, verdict.score, 1e-3f)
    }

    /** 人离得太远（肩宽过小）时放弃对齐，由界面退回静态蒙版。 */
    @Test fun fitGivesUpWhenBodyIsTooSmall() {
        val t = template(PoseId.STAND_FRONT)
        val tiny = BodyPose(t.joints.mapValues { (_, p) -> JointPoint(0.5f + p.x * 0.05f, 0.5f + p.y * 0.05f, 1f) })
        assertNull(PoseFitter.fit(t, tiny))
    }

    @Test fun fitGivesUpWithoutShoulders() {
        val t = template(PoseId.STAND_FRONT)
        val noShoulders = BodyPose(mapOf(Joint.NOSE to JointPoint(0.5f, 0.1f)))
        assertNull(PoseFitter.fit(t, noShoulders))
    }

    /** 可见度不足的关节视为看不见，不参与对齐与评分。 */
    @Test fun lowVisibilityJointsAreIgnored() {
        val t = template(PoseId.STAND_FRONT)
        val joints = t.joints.mapValues { (_, p) -> JointPoint(p.x, p.y, 1f) }.toMutableMap()
        joints[Joint.LEFT_ANKLE] = joints.getValue(Joint.LEFT_ANKLE).copy(visibility = 0.2f)
        val body = BodyPose(joints)
        assertNull(body.joint(Joint.LEFT_ANKLE))
        val fit = PoseFitter.fit(t, body)!!
        val verdict = PoseCoach.judge(t, fit, body)
        assertEquals(t.joints.size - 2 /* 双肩不评分 */ - 1 /* 左踝看不见 */, verdict.comparedCount)
        assertTrue(verdict.matched)
    }

    /** 一只手没对上：分数下降、给出针对那只手的提示，但整体不崩。 */
    @Test fun misplacedWristLowersScoreAndNamesTheWrist() {
        val t = template(PoseId.STAND_FRONT)
        val joints = t.joints.mapValues { (_, p) -> JointPoint(p.x, p.y, 1f) }.toMutableMap()
        val wrist = joints.getValue(Joint.LEFT_WRIST)
        // 往下移 1.2 个肩宽（模板肩宽 0.2）
        joints[Joint.LEFT_WRIST] = wrist.copy(y = wrist.y + 0.24f)
        val body = BodyPose(joints)
        val verdict = PoseCoach.judge(t, PoseFitter.fit(t, body)!!, body)
        assertTrue("score should drop: ${verdict.score}", verdict.score < 0.95f)
        assertTrue("wrist should be flagged", verdict.deltas.any { it.joint == Joint.LEFT_WRIST })
        assertTrue("hint should mention 手: ${verdict.hint}", verdict.hint?.contains("手") == true)
    }

    /** 整个人歪掉：不达标，并且提示里有可执行的纠正。 */
    @Test fun wrongPoseIsNotMatchedAndGetsAHint() {
        val t = template(PoseId.STAND_FRONT)
        // 用「托腮」的骨骼去套「正面站姿」
        val other = template(PoseId.HANDS_FACE)
        val body = BodyPose(other.joints.mapValues { (_, p) -> JointPoint(p.x, p.y, 1f) })
        val fit = PoseFitter.fit(t, body)
        assertNotNull(fit)
        val verdict = PoseCoach.judge(t, fit!!, body)
        assertFalse("different pose must not match", verdict.matched)
        assertTrue("hint expected: ${verdict.hint}", !verdict.hint.isNullOrBlank())
    }

    /** 半身入镜：参与关节数不足时不下结论，改为提示退后。 */
    @Test fun tooFewVisibleJointsIsNotConfident() {
        val t = template(PoseId.STAND_FRONT)
        val body = BodyPose(
            mapOf(
                Joint.LEFT_SHOULDER to JointPoint(0.40f, 0.215f, 1f),
                Joint.RIGHT_SHOULDER to JointPoint(0.60f, 0.215f, 1f),
                Joint.NOSE to JointPoint(0.5f, 0.12f, 1f),
                // 双腿看不见
            ),
        )
        val verdict = PoseCoach.judge(t, PoseFitter.fit(t, body)!!, body)
        assertFalse(verdict.confident)
        assertFalse(verdict.matched)
        assertTrue(verdict.hint!!.contains("退"))
    }

    @Test fun noVisibleJointGetsFramingHint() {
        val t = template(PoseId.STAND_FRONT)
        val body = BodyPose(
            mapOf(
                Joint.LEFT_SHOULDER to JointPoint(0.40f, 0.215f, 1f),
                Joint.RIGHT_SHOULDER to JointPoint(0.60f, 0.215f, 1f),
            ),
        )
        val verdict = PoseCoach.judge(t, PoseFitter.fit(t, body)!!, body)
        assertEquals(0, verdict.comparedCount)
        assertTrue(verdict.hint!!.contains("画面"))
    }

    /**
     * 镜像判断只在「模板与真人的肩线倾斜方向都足够明确」时才给建议。
     *
     * 注意：现有 12 个模板的肩线倾斜都不超过肩宽的 10%，低于 12% 的判定线，
     * 所以对真实模板，肩线水平时一律沿用 current，不会自动翻转。
     * 自动跟随模特转身需要引入髋线 / 手臂等更有方向性的信息，是后续优化项。
     */
    @Test fun mirrorIsRequestedWhenBothShoulderLinesTiltOpposite() {
        // 自造一个右肩明显偏低的模板（高差 = 肩宽的 50%）
        val tilted = PoseGuide.template(PoseId.STAND_FRONT).copy(
            joints = mapOf(
                Joint.LEFT_SHOULDER to PosePoint(0.40f, 0.20f),
                Joint.RIGHT_SHOULDER to PosePoint(0.60f, 0.30f),
            ),
        )
        // 真人左肩低：方向相反 → 需要镜像
        val leftLower = BodyPose(
            mapOf(
                Joint.LEFT_SHOULDER to JointPoint(0.30f, 0.35f, 1f),
                Joint.RIGHT_SHOULDER to JointPoint(0.50f, 0.25f, 1f),
            ),
        )
        assertTrue(PoseFitter.shouldMirror(tilted, leftLower, current = false))
        // 真人右肩低：方向一致 → 不需要镜像
        val rightLower = BodyPose(
            mapOf(
                Joint.LEFT_SHOULDER to JointPoint(0.30f, 0.25f, 1f),
                Joint.RIGHT_SHOULDER to JointPoint(0.50f, 0.35f, 1f),
            ),
        )
        assertFalse(PoseFitter.shouldMirror(tilted, rightLower, current = true))
    }

    /** 真人肩线接近水平：方向不可信，沿用 current，避免来回翻。 */
    @Test fun mirrorIsKeptWhenBodyShouldersAreLevel() {
        val tilted = PoseGuide.template(PoseId.STAND_FRONT).copy(
            joints = mapOf(
                Joint.LEFT_SHOULDER to PosePoint(0.40f, 0.20f),
                Joint.RIGHT_SHOULDER to PosePoint(0.60f, 0.30f),
            ),
        )
        val level = BodyPose(
            mapOf(
                Joint.LEFT_SHOULDER to JointPoint(0.40f, 0.30f, 1f),
                Joint.RIGHT_SHOULDER to JointPoint(0.60f, 0.30f, 1f),
            ),
        )
        assertTrue(PoseFitter.shouldMirror(tilted, level, current = true))
        assertFalse(PoseFitter.shouldMirror(tilted, level, current = false))
    }

    /** 现有模板肩线都接近水平：无论真人怎么站，都不自动翻转。 */
    @Test fun existingTemplatesNeverAutoMirrorBecauseTheirShouldersAreLevel() {
        PoseId.entries.forEach { id ->
            val t = template(id)
            val rightLower = BodyPose(
                mapOf(
                    Joint.LEFT_SHOULDER to JointPoint(0.30f, 0.25f, 1f),
                    Joint.RIGHT_SHOULDER to JointPoint(0.50f, 0.35f, 1f),
                ),
            )
            assertFalse("$id", PoseFitter.shouldMirror(t, rightLower, current = false))
            assertTrue("$id", PoseFitter.shouldMirror(t, rightLower, current = true))
        }
    }

    /** 镜像模板与原模板的关节：左右标签互换、x 关于画框中线对称。 */
    @Test fun mirroredTemplateSwapsAndFlipsJoints() {
        val t = template(PoseId.STAND_FRONT)
        val m = template(PoseId.STAND_FRONT, mirror = true)
        assertEquals(t.joints.keys, m.joints.keys)
        t.joints.forEach { (j, p) ->
            val mirrored = m.joints.getValue(PoseCoach.swap(j))
            assertEquals("$j x", 1f - p.x, mirrored.x, 1e-6f)
            assertEquals("$j y", p.y, mirrored.y, 1e-6f)
        }
    }

    /**
     * 镜像的对称性：画面左右翻转后，用镜像模板去套，结论必须与翻转前完全一致。
     *
     * 「画面翻转」对模板意味着换标签 + x 取反（PoseGuide.template(mirror = true)），
     * 对真人同样意味着换标签 + x 取反——两边必须用同一种翻转，才是同一个场景。
     */
    @Test fun mirroredSceneScoresTheSameAsOriginal() {
        PoseId.entries.forEach { id ->
            val template = template(id)
            val body = bodyFrom(template)
            val original = PoseCoach.judge(template, PoseFitter.fit(template, body)!!, body)

            val mirroredTemplate = template(id, mirror = true)
            val mirroredBody = BodyPose(
                template.joints.entries.associate { (j, p) ->
                    PoseCoach.swap(j) to JointPoint(1f - p.x, p.y, 1f)
                },
            )
            val mirrored = PoseCoach.judge(
                mirroredTemplate,
                PoseFitter.fit(mirroredTemplate, mirroredBody)!!,
                mirroredBody,
            )
            assertEquals("$id score", original.score, mirrored.score, 1e-4f)
            assertEquals("$id matched", original.matched, mirrored.matched)
            assertEquals("$id compared", original.comparedCount, mirrored.comparedCount)
        }
    }

    /**
     * 误用示范（故意保留）：只翻转画面、不翻转模板，刚体对齐会把模板转 180° 去硬凑
     * 左右相反的肩线，头就朝下了。
     *
     * 这说明调用方必须保证模板与真人的左右约定一致：
     * 画面镜像时要么用 PoseGuide.template(mirror = true)，要么把真人的关节标签换过来。
     */
    @Test fun mismatchedSidesFlipTheTemplateUpsideDown() {
        val t = template(PoseId.HANDS_FACE)
        val mirroredBody = BodyPose(t.joints.mapValues { (_, p) -> JointPoint(1f - p.x, p.y, 1f) })
        val fit = PoseFitter.fit(t, mirroredBody)!!
        val noseTarget = fit.map(t.joints.getValue(Joint.NOSE))
        val hipTarget = fit.map(t.joints.getValue(Joint.LEFT_HIP))
        assertFalse("head should end up below hips on mismatch", noseTarget.y < hipTarget.y)
    }

    /** 正确做法：画面翻转时模板也翻转，头仍然朝上。 */
    @Test fun mirroredTemplateKeepsHeadUpOnMirroredBody() {
        val t = template(PoseId.HANDS_FACE, mirror = true)
        val mirroredBody = BodyPose(t.joints.mapValues { (_, p) -> JointPoint(p.x, p.y, 1f) })
        val fit = PoseFitter.fit(t, mirroredBody)!!
        val noseTarget = fit.map(t.joints.getValue(Joint.NOSE))
        val hipTarget = fit.map(t.joints.getValue(Joint.LEFT_HIP))
        assertTrue(noseTarget.y < hipTarget.y)
    }

    @Test fun swapIsItsOwnInverse() {
        Joint.entries.forEach { j -> assertEquals(j, PoseCoach.swap(PoseCoach.swap(j))) }
    }

    @Test fun framingAdviceFlagsHeadTooCloseToTop() {
        val body = BodyPose(
            mapOf(
                Joint.LEFT_SHOULDER to JointPoint(0.40f, 0.14f, 1f),
                Joint.RIGHT_SHOULDER to JointPoint(0.60f, 0.14f, 1f),
                Joint.NOSE to JointPoint(0.5f, 0.03f, 1f),
            ),
        )
        assertTrue(PoseCoach.framingAdvice(body)!!.contains("贴边"))
    }

    @Test fun framingAdviceFlagsDeadCenter() {
        val body = BodyPose(
            mapOf(
                Joint.LEFT_SHOULDER to JointPoint(0.41f, 0.30f, 1f),
                Joint.RIGHT_SHOULDER to JointPoint(0.59f, 0.30f, 1f),
                Joint.NOSE to JointPoint(0.5f, 0.20f, 1f),
            ),
        )
        assertTrue(PoseCoach.framingAdvice(body)!!.contains("三分线"))
    }

    @Test fun framingAdviceIsSilentOnGoodFraming() {
        val body = BodyPose(
            mapOf(
                Joint.LEFT_SHOULDER to JointPoint(0.66f, 0.30f, 1f),
                Joint.RIGHT_SHOULDER to JointPoint(0.86f, 0.30f, 1f),
                Joint.NOSE to JointPoint(0.76f, 0.20f, 1f),
            ),
        )
        assertNull(PoseCoach.framingAdvice(body))
    }

    @Test fun shoulderWidthIgnoresLowVisibilityJoints() {
        val body = BodyPose(
            mapOf(
                Joint.LEFT_SHOULDER to JointPoint(0f, 0f, 1f),
                Joint.RIGHT_SHOULDER to JointPoint(0.30f, 0.40f, 0.1f),
            ),
        )
        assertEquals(0f, body.shoulderWidth, 1e-6f)
        assertFalse(body.hasUpperBody)
    }

    @Test fun distanceIsEuclidean() {
        assertEquals(5f, BodyPose.distance(0f, 0f, 3f, 4f), 1e-6f)
        assertEquals(0.2f, abs(BodyPose.distance(0f, 0f, -0.2f, 0f)), 1e-6f)
    }
}
