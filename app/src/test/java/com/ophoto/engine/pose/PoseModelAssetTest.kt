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

/** 守住 v2.1.0 的模型替换：heavy 资产在包里、字节与 SHA-256 和 MODEL_NOTICE 一致、lite 已移除。 */
@RunWith(RobolectricTestRunner::class)
class PoseModelAssetTest {

    @Test
    fun heavyModelIsBundledWithExpectedDigestAndLiteIsGone() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val assets = context.assets
        val names = assets.list("ai")?.toList().orEmpty()
        assertTrue("heavy 模型必须存在", "pose_landmarker_heavy.task" in names)
        assertFalse("lite 模型应从包里移除", "pose_landmarker_lite.task" in names)
        assertEquals("ai/pose_landmarker_heavy.task", PoseLandmarkerEstimator.MODEL_ASSET_PATH)

        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        assets.open(PoseLandmarkerEstimator.MODEL_ASSET_PATH).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
                digest.update(buffer, 0, n)
            }
        }
        assertEquals(30_664_242L, total)
        assertEquals(
            "64437af838a65d18e5ba7a0d39b465540069bc8aae8308de3e318aad31fcbc7b",
            digest.digest().joinToString("") { "%02x".format(it) },
        )
    }
}
