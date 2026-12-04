package com.ophoto.engine.pose

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 关键点 → 画面坐标的换算：镜像、旋转、左右对应都不能出错。 */
class LandmarkMapperTest {

    /** 构造一帧模型输出：33 个点，只填我们用得到的。 */
    private fun frame(): MutableList<FloatArray> = MutableList(33) { FloatArray(3) }

    private fun put(pts: MutableList<FloatArray>, index: Int, x: Float, y: Float, v: Float = 1f) {
        pts[index] = floatArrayOf(x, y, v)
    }

    /**
     * 一帧「模特面对镜头、正面站立」的真实模型输出。
     *
     * 模型报告的是解剖学左右：模特的解剖学左肩（index 11）出现在画面**右侧**（x 大）。
     * 换算成屏幕约定后，LEFT_SHOULDER 应在画面左侧（x=0.40）。
     */
    private fun facingCamera(): MutableList<FloatArray> {
        val pts = frame()
        put(pts, 0, 0.50f, 0.12f) // nose
        put(pts, 11, 0.60f, 0.30f) // 解剖学左肩 → 画面右侧
        put(pts, 12, 0.40f, 0.30f) // 解剖学右肩 → 画面左侧
        put(pts, 23, 0.54f, 0.55f) // 解剖学左髋 → 画面右侧
        put(pts, 24, 0.46f, 0.55f) // 解剖学右髋 → 画面左侧
        return pts
    }

    /** 默认换算（swapSides = true）：解剖学左右被换成屏幕左右。 */
    @Test fun mapsLandmarksToScreenSidedJoints() {
        val body = LandmarkMapper.toBodyPose(facingCamera(), 256, 341)!!
        assertEquals(0.50f, body.nose!!.x, 1e-6f)
        assertEquals(0.12f, body.nose!!.y, 1e-6f)
        // 解剖学左肩（x=0.60）被标成屏幕右侧的 RIGHT_SHOULDER
        assertEquals(0.60f, body.rightShoulder!!.x, 1e-6f)
        assertEquals(0.40f, body.leftShoulder!!.x, 1e-6f)
        assertTrue(body.leftShoulder!!.x < body.rightShoulder!!.x)
        assertEquals(0.20f, body.shoulderWidth, 1e-5f)
        assertEquals(0.54f, body.joints.getValue(Joint.RIGHT_HIP).x, 1e-6f)
    }

    /** 关掉换算（背影等场景）：标签保持解剖学含义，位置原样保留。 */
    @Test fun swapSidesFalseKeepsAnatomicalLabels() {
        val body = LandmarkMapper.toBodyPose(facingCamera(), 256, 341, swapSides = false)!!
        assertEquals(0.60f, body.leftShoulder!!.x, 1e-6f)
        assertEquals(0.40f, body.rightShoulder!!.x, 1e-6f)
    }

    @Test fun lowVisibilityJointsAreKeptButNotReturnedByJoint() {
        val pts = facingCamera()
        put(pts, 27, 0.45f, 0.95f, 0.2f) // 解剖学左踝几乎看不见
        val body = LandmarkMapper.toBodyPose(pts, 256, 341)!!
        val labelled = PoseCoach.swap(Joint.LEFT_ANKLE)
        assertNull(body.joint(labelled))
        assertEquals(0.2f, body.joints.getValue(labelled).visibility, 1e-6f)
    }

    @Test fun emptyInputYieldsNull() {
        assertNull(LandmarkMapper.toBodyPose(emptyList(), 256, 341))
        assertNull(LandmarkMapper.toBodyPose(facingCamera(), 0, 341))
        assertNull(LandmarkMapper.toBodyPose(facingCamera(), 256, 0))
    }

    /** 仅翻转 x（取帧路径未沿用 PreviewView 镜像时使用）：y 不动。 */
    @Test fun mirroredFlipsXOnly() {
        val plain = LandmarkMapper.toBodyPose(facingCamera(), 256, 341)!!
        val mirrored = LandmarkMapper.toBodyPose(facingCamera(), 256, 341, mirrored = true)!!
        Joint.entries.forEach { j ->
            val a = plain.joints[j] ?: return@forEach
            val b = mirrored.joints[j] ?: return@forEach
            assertEquals("$j x", 1f - a.x, b.x, 1e-6f)
            assertEquals("$j y", a.y, b.y, 1e-6f)
        }
        assertTrue(mirrored.leftShoulder!!.x > mirrored.rightShoulder!!.x)
    }

    /** 四个旋转角连起来必须回到原点，且每一步都落在 0..1。 */
    @Test fun rotationsComposeToIdentity() {
        val pts = facingCamera()
        val r0 = LandmarkMapper.toBodyPose(pts, 256, 341, LandmarkMapper.FrameRotation.ROTATION_0)!!
        val r90 = LandmarkMapper.toBodyPose(pts, 256, 341, LandmarkMapper.FrameRotation.ROTATION_90)!!
        val r180 = LandmarkMapper.toBodyPose(pts, 256, 341, LandmarkMapper.FrameRotation.ROTATION_180)!!
        val r270 = LandmarkMapper.toBodyPose(pts, 256, 341, LandmarkMapper.FrameRotation.ROTATION_270)!!

        val nose0 = r0.nose!!
        assertEquals(1f - nose0.y, r90.nose!!.x, 1e-5f)
        assertEquals(nose0.x, r90.nose!!.y, 1e-5f)
        assertEquals(1f - nose0.x, r180.nose!!.x, 1e-5f)
        assertEquals(1f - nose0.y, r180.nose!!.y, 1e-5f)
        assertEquals(nose0.y, r270.nose!!.x, 1e-5f)
        assertEquals(1f - nose0.x, r270.nose!!.y, 1e-5f)

        listOf(r90, r180, r270).forEach { body ->
            body.joints.values.forEach { p ->
                assertTrue("x in range: ${p.x}", p.x in 0f..1f)
                assertTrue("y in range: ${p.y}", p.y in 0f..1f)
            }
        }
    }

    /** 旋转不改变肩宽：刚体变换。 */
    @Test fun rotationPreservesShoulderWidth() {
        val pts = facingCamera()
        val w0 = LandmarkMapper.toBodyPose(pts, 256, 341)!!.shoulderWidth
        LandmarkMapper.FrameRotation.entries.forEach { r ->
            val w = LandmarkMapper.toBodyPose(pts, 256, 341, r)!!.shoulderWidth
            assertEquals("$r", w0, w, 1e-5f)
        }
    }

    @Test fun visibilityIsClamped() {
        val pts = facingCamera()
        put(pts, 0, 0.5f, 0.12f, 7f)
        put(pts, 11, 0.4f, 0.3f, -3f)
        val body = LandmarkMapper.toBodyPose(pts, 256, 341)!!
        assertEquals(1f, body.nose!!.visibility, 1e-6f)
        // index 11 是解剖学左肩，默认换算后落在屏幕右侧
        assertEquals(0f, body.joints.getValue(PoseCoach.swap(Joint.LEFT_SHOULDER)).visibility, 1e-6f)
    }

    @Test fun outOfRangeCoordinatesAreClampedIntoFrame() {
        val pts = facingCamera()
        put(pts, 0, 1.4f, -0.3f)
        val body = LandmarkMapper.toBodyPose(pts, 256, 341)!!
        assertEquals(1f, body.nose!!.x, 1e-6f)
        assertEquals(0f, body.nose!!.y, 1e-6f)
    }

    @Test fun isUsableRequiresBothShouldersWideEnough() {
        val good = LandmarkMapper.toBodyPose(facingCamera(), 256, 341)!!
        assertTrue(LandmarkMapper.isUsable(good))

        val far = facingCamera().also {
            put(it, 11, 0.51f, 0.30f)
            put(it, 12, 0.49f, 0.30f)
        }
        assertFalse(LandmarkMapper.isUsable(LandmarkMapper.toBodyPose(far, 256, 341)!!))

        val oneShoulder = frame().also {
            put(it, 11, 0.40f, 0.30f)
        }
        assertFalse(LandmarkMapper.isUsable(LandmarkMapper.toBodyPose(oneShoulder, 256, 341)!!))
    }

    @Test fun modelIndexCoversEveryJointWeUse() {
        assertEquals(Joint.entries.size, LandmarkMapper.MODEL_INDEX.size)
        assertEquals(LandmarkMapper.MODEL_INDEX.values.size, LandmarkMapper.MODEL_INDEX.values.toSet().size)
        LandmarkMapper.MODEL_INDEX.values.forEach { assertTrue(it in 0..32) }
    }
}
