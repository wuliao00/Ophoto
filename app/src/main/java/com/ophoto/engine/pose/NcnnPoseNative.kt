package com.ophoto.engine.pose

import android.content.res.AssetManager
import androidx.annotation.Keep

/**
 * v2.3.0 ncnn JNI 入口（libophoto_ncnn.so）。
 * 模型加载与推理在 native 层完成，Kotlin 负责图像预处理 / 后处理。
 */
@Keep
internal object NcnnPoseNative {

    init {
        System.loadLibrary("ophoto_ncnn")
    }

    external fun nativeCreate(
        assets: AssetManager,
        useVulkan: Boolean,
        threads: Int,
        outInfo: IntArray,
    ): Long

    external fun nativeDetect(
        handle: Long,
        input: FloatArray,
        outBoxes: FloatArray,
        outScores: FloatArray,
        outMeta: IntArray,
    ): Boolean

    external fun nativePose(
        handle: Long,
        input: FloatArray,
        outX: FloatArray,
        outY: FloatArray,
        outMeta: IntArray,
    ): Boolean

    external fun nativeDestroy(handle: Long)
}
