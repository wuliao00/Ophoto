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
    fun ncnnPoseAndYoloxTinyModelsMatchTheirRecordedDigests() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val names = context.assets.list("ai")?.toList().orEmpty()
        assertFalse("v2.3.0 起不再打包 ONNX 模型", names.any { it.endsWith(".onnx") })
        assertEquals("ai/rtmpose_m_body7_256x192.ncnn.param", NcnnPoseEstimator.POSE_PARAM_ASSET)
        assertEquals("ai/rtmpose_m_body7_256x192.ncnn.bin", NcnnPoseEstimator.POSE_MODEL_ASSET)
        assertEquals("ai/yolox_tiny_person_416_focus.ncnn.param", NcnnPoseEstimator.DET_PARAM_ASSET)
        assertEquals("ai/yolox_tiny_person_416_focus.ncnn.bin", NcnnPoseEstimator.DET_MODEL_ASSET)

        val (poseParamSize, poseParamSha) = digest(context, NcnnPoseEstimator.POSE_PARAM_ASSET)
        assertEquals(18_829L, poseParamSize)
        assertEquals("a99cfa8deefb5da8bc891d657bdae0da75ceca6ddbbdc1eabd4f5c9b661990a0", poseParamSha)

        val (poseSize, poseSha) = digest(context, NcnnPoseEstimator.POSE_MODEL_ASSET)
        assertEquals(54_304_240L, poseSize)
        assertEquals("54f907da406bf06c05171bb85f05311989fed81d90c156cab0aa083f887556ec", poseSha)

        val (detParamSize, detParamSha) = digest(context, NcnnPoseEstimator.DET_PARAM_ASSET)
        assertEquals(22_633L, detParamSize)
        assertEquals("1609ca259cfec6c2f53329857212b63655aa2602e5da1adc04f30be209bfb562", detParamSha)

        val (detSize, detSha) = digest(context, NcnnPoseEstimator.DET_MODEL_ASSET)
        assertEquals(10_197_728L, detSize)
        assertEquals("9565c6674ebab30f7d11d4e34255277f8c500a1ef7247db906078158a3a3d070", detSha)
    }
}
