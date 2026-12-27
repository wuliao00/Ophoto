package com.ophoto.engine.pose

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.security.MessageDigest

/** 模型资产守门：字节数与 SHA-256 必须与 MODEL_NOTICE 一致；被替换的 lite 不得残留。 */
@RunWith(RobolectricTestRunner::class)
class PoseModelAssetTest {

    private fun digest(context: Context, path: String): Pair<Long, String> {
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        context.assets.open(path).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
                digest.update(buffer, 0, n)
            }
        }
        return total to digest.digest().joinToString("") { "%02x".format(it) }
    }

    @Test
    fun heavyModelIsBundledWithExpectedDigestAndLiteIsGone() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val names = context.assets.list("ai")?.toList().orEmpty()
        assertTrue("heavy 模型必须存在", "pose_landmarker_heavy.task" in names)
        assertFalse("lite 模型应从包里移除", "pose_landmarker_lite.task" in names)
        assertEquals("ai/pose_landmarker_heavy.task", PoseLandmarkerEstimator.MODEL_ASSET_PATH)

        val (size, sha) = digest(context, PoseLandmarkerEstimator.MODEL_ASSET_PATH)
        assertEquals(30_664_242L, size)
        assertEquals("64437af838a65d18e5ba7a0d39b465540069bc8aae8308de3e318aad31fcbc7b", sha)
    }

    @Test
    fun rtmpPoseAndYoloxTinyModelsMatchTheirRecordedDigests() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val names = context.assets.list("ai")?.toList().orEmpty()
        assertTrue("RTMPose-m ONNX 必须存在", "rtmpose_m_body7_256x192.onnx" in names)
        assertTrue("YOLOX-tiny ONNX 必须存在", "yolox_tiny_person_416.onnx" in names)
        assertEquals("ai/rtmpose_m_body7_256x192.onnx", RtmpPoseEstimator.RTM_POSE_ASSET)
        assertEquals("ai/yolox_tiny_person_416.onnx", RtmpPoseEstimator.RTM_DET_ASSET)

        val (poseSize, poseSha) = digest(context, RtmpPoseEstimator.RTM_POSE_ASSET)
        assertEquals(54_330_655L, poseSize)
        assertEquals("5c0a4bf67953e6d2ac43ce15e77dc9d5d354ae18430a47d2c5963a7bc5683e3c", poseSha)

        val (detSize, detSha) = digest(context, RtmpPoseEstimator.RTM_DET_ASSET)
        assertEquals(20_283_006L, detSize)
        assertEquals("ceb11c07298f95c50d7c5abeb906d03340c85f23aa79e3e66966e7fb6c307250", detSha)
    }
}
