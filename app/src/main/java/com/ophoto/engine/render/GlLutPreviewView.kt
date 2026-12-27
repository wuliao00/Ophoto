package com.ophoto.engine.render

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.view.Surface
import androidx.camera.core.Preview
import androidx.core.content.ContextCompat
import com.ophoto.engine.filter.CubeLut3D
import com.ophoto.engine.filter.FilterParams
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Hardware-accelerated OpenGL ES 3.0 Camera Preview View:
 * Connects directly to CameraX [Preview.SurfaceProvider] via [SurfaceTexture] and renders
 * real-time `.cube` 3D LUTs, color grading, focus peaking, and zebra stripes on the GPU.
 */
class GlLutPreviewView(context: Context) : GLSurfaceView(context), GLSurfaceView.Renderer {

    private val shader = GlFilterShaderProgram()
    private val texMatrix = FloatArray(16)
    private var oesTextureId = 0
    private var surfaceTexture: SurfaceTexture? = null
    private var activeSurface: Surface? = null
    private var viewportW = 1
    private var viewportH = 1
    private val startNano = System.nanoTime()

    @Volatile
    private var currentParams = FilterParams()

    @Volatile
    private var currentStrength = 0.85f

    @Volatile
    private var peakingColor = FocusPeakingColor.OFF

    @Volatile
    private var peakingSensitivity = 0.5f

    @Volatile
    private var enableZebra = false

    @Volatile
    private var pendingLut: CubeLut3D? = null

    @Volatile
    private var lutDirty = false

    /** 场景识别按需回读：仅当有等待者时才在下一帧读回一小块像素。 */
    @Volatile
    private var pendingReadback: ((IntArray, Int, Int) -> Unit)? = null

    private val readbackLock = Any()

    /**
     * 请求一帧缩小的 ARGB 像素，用于场景识别。
     * 回调在 GL 线程执行，应当只做轻量拷贝。
     */
    /**
     * 请求一帧回读。[maxEdgeCap] 默认 160（场景识别的小图）；RTMPose 需要更高分辨率时可放宽到 640。
     * 注意：回读按输出行数逐行 glReadPixels，行数越多越慢。
     */
    fun requestFramePixels(maxEdge: Int, maxEdgeCap: Int = 160, onReady: (IntArray, Int, Int) -> Unit) {
        synchronized(readbackLock) { pendingReadback = onReady }
        pendingMaxEdge = maxEdge.coerceIn(8, maxEdgeCap.coerceIn(8, 1024))
        requestRender()
    }

    fun cancelFramePixels() {
        synchronized(readbackLock) { pendingReadback = null }
    }

    @Volatile
    private var pendingMaxEdge: Int = 96

    /** 大尺寸回读（RTMPose 640px）复用同一块整帧缓冲，避免每帧分配 10MB。 */
    private var fullFrameReadbackBuffer: ByteBuffer? = null

    private var onSurfaceReadyCallback: ((Preview.SurfaceProvider) -> Unit)? = null
    @Volatile
    private var initializationError: Throwable? = null
    init {
        val supportsEs3 = (context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager)
            .deviceConfigurationInfo.reqGlEsVersion >= 0x30000
        if (!supportsEs3) throw UnsupportedOperationException("此设备不支持 OpenGL ES 3.0")
        setEGLContextClientVersion(3)
        setRenderer(this)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun setSurfaceProviderListener(listener: (Preview.SurfaceProvider) -> Unit) {
        onSurfaceReadyCallback = listener
        val error = initializationError ?: return
        onSurfaceReadyCallback = null
        throw IllegalStateException("实时滤镜初始化失败，已回退到普通预览", error)
    }

    fun updateRenderState(
        params: FilterParams,
        strength: Float,
        lut: CubeLut3D?,
        peaking: FocusPeakingColor,
        peakingLevel: Float,
        zebra: Boolean,
    ) {
        currentParams = params
        currentStrength = strength
        peakingColor = peaking
        peakingSensitivity = peakingLevel
        enableZebra = zebra
        if (pendingLut !== lut) {
            pendingLut = lut
            lutDirty = true
        }
        requestRender()
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        // GL context may be recreated after backgrounding: release the previous generation first.
        shader.release()
        if (oesTextureId != 0) GLES30.glDeleteTextures(1, intArrayOf(oesTextureId), 0)
        activeSurface?.release()
        surfaceTexture?.release()
        activeSurface = null
        surfaceTexture = null
        val textures = IntArray(1)
        GLES30.glGenTextures(1, textures, 0)
        oesTextureId = textures[0]
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

        try {
            shader.initialize()
            initializationError = null
        } catch (error: Throwable) {
            initializationError = error
            return
        }

        val st = SurfaceTexture(oesTextureId)
        st.setOnFrameAvailableListener { requestRender() }
        surfaceTexture = st
        lutDirty = true

        val mainExecutor = ContextCompat.getMainExecutor(context)
        val provider = Preview.SurfaceProvider { request ->
            val resolution = request.resolution
            st.setDefaultBufferSize(resolution.width, resolution.height)
            activeSurface?.release()
            val surface = Surface(st)
            activeSurface = surface
            request.provideSurface(surface, mainExecutor) {
                if (activeSurface === surface) {
                    activeSurface = null
                }
                surface.release()
            }
        }
        mainExecutor.execute {
            onSurfaceReadyCallback?.invoke(provider)
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportW = width.coerceAtLeast(1)
        viewportH = height.coerceAtLeast(1)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES30.glClearColor(0.035f, 0.04f, 0.05f, 1.0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

        val st = surfaceTexture ?: return
        runCatching {
            st.updateTexImage()
            st.getTransformMatrix(texMatrix)
        }

        if (lutDirty) {
            shader.uploadLut3D(pendingLut)
            lutDirty = false
        }

        val elapsedSec = ((System.nanoTime() - startNano) / 1_000_000_000.0).toFloat()
        shader.drawFrame(
            oesTextureId = oesTextureId,
            texMatrix = texMatrix,
            viewportWidth = viewportW,
            viewportHeight = viewportH,
            params = currentParams,
            strength = currentStrength,
            peakingColor = peakingColor,
            peakingSensitivity = peakingSensitivity,
            enableZebra = enableZebra,
            frameTimeSec = elapsedSec,
        )

        // 场景识别按需回读：仅当有等待者时才读像素
        val readback: ((IntArray, Int, Int) -> Unit)? = synchronized(readbackLock) {
            val pending = pendingReadback
            pendingReadback = null
            pending
        }
        if (readback != null) {
            readbackPixels(readback)
        }
    }

    /**
     * 按目标尺寸回读：GL 原点在左下，行序在此翻转成位图朝向。
     * 大图（RTMPose 640px，输出 ≥240 行）整帧一次 glReadPixels 后 CPU 降采样，避免数百次同步回读；
     * 小图（场景 96/160 行）仍按行读取，传输量更小。
     */
    private fun readbackPixels(onReady: (IntArray, Int, Int) -> Unit) {
        val srcW = viewportW
        val srcH = viewportH
        if (srcW <= 0 || srcH <= 0) return
        val scale = minOf(1f, pendingMaxEdge.toFloat() / max(srcW, srcH))
        val w = (srcW * scale).toInt().coerceAtLeast(8)
        val h = (srcH * scale).toInt().coerceAtLeast(8)
        val out = IntArray(w * h)
        val ok = if (h >= 240 && w < srcW) {
            runCatching {
                val needed = srcW * srcH * 4
                var frame = fullFrameReadbackBuffer
                if (frame == null || frame.capacity() < needed) {
                    frame = ByteBuffer.allocateDirect(needed).order(ByteOrder.nativeOrder())
                    fullFrameReadbackBuffer = frame
                }
                frame.position(0)
                GLES30.glReadPixels(0, 0, srcW, srcH, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, frame)
                frame.position(0)
                for (y in 0 until h) {
                    val glY = (y * srcH / h).coerceIn(0, srcH - 1)
                    val rowBase = glY * srcW * 4
                    for (x in 0 until w) {
                        val sx = (x * srcW / w).coerceIn(0, srcW - 1)
                        val i = rowBase + sx * 4
                        val r = frame.get(i).toInt() and 0xFF
                        val g = frame.get(i + 1).toInt() and 0xFF
                        val b = frame.get(i + 2).toInt() and 0xFF
                        out[y * w + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            }.isSuccess
        } else {
            val rowBytes = srcW * 4
            val row = ByteBuffer.allocateDirect(rowBytes).order(ByteOrder.nativeOrder())
            runCatching {
                for (y in 0 until h) {
                    // 输出的第 y 行对应 GL 自下而上的第 y 行
                    val glY = (y * srcH / h).coerceIn(0, srcH - 1)
                    row.position(0)
                    GLES30.glReadPixels(0, glY, srcW, 1, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, row)
                    row.position(0)
                    for (x in 0 until w) {
                        val sx = (x * srcW / w).coerceIn(0, srcW - 1)
                        val i = sx * 4
                        val r = row.get(i).toInt() and 0xFF
                        val g = row.get(i + 1).toInt() and 0xFF
                        val b = row.get(i + 2).toInt() and 0xFF
                        out[y * w + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            }.isSuccess
        }
        if (ok) onReady(out, w, h)
    }

    override fun onDetachedFromWindow() {
        queueEvent {
            activeSurface?.release()
            activeSurface = null
            surfaceTexture?.release()
            surfaceTexture = null
            shader.release()
            if (oesTextureId != 0) {
                GLES30.glDeleteTextures(1, intArrayOf(oesTextureId), 0)
                oesTextureId = 0
            }
        }
        fullFrameReadbackBuffer = null
        activeSurface?.release()
        activeSurface = null
        super.onDetachedFromWindow()
    }
}
