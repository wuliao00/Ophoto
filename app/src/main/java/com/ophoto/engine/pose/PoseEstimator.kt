package com.ophoto.engine.pose

import android.content.Context
import android.graphics.Bitmap
import com.ophoto.data.local.PoseEngine
import com.ophoto.engine.scene.SubjectSummary

/**
 * 端侧姿态模型统一入口：MediaPipe Pose Landmarker Heavy 与 RTMPose-m（ONNX Runtime）可切换。
 * 两者都只吐 [SubjectSummary]（主体中心 / 头 / 肩宽 / 身高占比 / 肩倾斜），下游顾问逻辑零改动。
 */
interface PoseEstimator {
    val engine: PoseEngine
    val isReady: Boolean
    val delegateName: String
    fun estimate(bitmap: Bitmap): SubjectSummary?
    fun close()
}

object PoseEstimatorFactory {
    fun create(context: Context, engine: PoseEngine): PoseEstimator = when (engine) {
        PoseEngine.MEDIAPIPE_HEAVY -> PoseLandmarkerEstimator(context)
        // v2.3.0 起 RTMPose-m 由 ncnn 执行（v2.2.0 的 ONNX Runtime 实现已退役）。
        // 这台 vivo 上 Vulkan 初始化 11.8s、单帧 0.33–0.44s，CPU 仅 0.11–0.13s，所以默认 CPU。
        PoseEngine.RTMPOSE_M -> NcnnPoseEstimator(context, preferVulkan = false)
    }
}
