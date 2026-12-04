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

    /** 当前占用回读槽的请求句柄；没有等待者时无意义，以 [pendingReadback] 是否为 null 为准。 */
    private var pendingToken: Any? = null

    private val readbackLock = Any()

    /**
     * 请求一帧缩小的 ARGB 像素，用于场景识别或姿势检测。
     * 回调在 GL 线程执行，应当只做轻量拷贝。
     *
     * @param maxEdge 最长边上限。场景识别用 96 足够；姿势检测需要看清肩线，用 256 左右。
     */
    fun requestFramePixels(maxEdge: Int, onReady: (IntArray, Int, Int) -> Unit) {
        requestFramePixelsTracked(maxEdge, onReady)
    }

    /**
     * 同 [requestFramePixels]，但返回本次请求的句柄，供 [cancelFramePixels] 精确取消。
     *
     * 回调槽只有一个：场景识别（约 1.5 秒一次）与姿势检测（约 400 毫秒一次）会交替占用。
     * 后来的请求会顶掉先前的等待者，所以取消时必须带上自己的句柄——
     * 否则一方超时取消，会把另一方刚挂上的回调一并清掉。
     */
    fun requestFramePixelsTracked(maxEdge: Int, onReady: (IntArray, Int, Int) -> Unit): Any {
        val token = Any()
        synchronized(readbackLock) {
            pendingToken = token
            pendingReadback = onReady
        }
        pendingMaxEdge = maxEdge.coerceIn(8, MAX_READBACK_EDGE)
        requestRender()
        return token
    }

    /** 取消指定的回读请求；句柄不匹配（已被顶掉或已完成）时什么都不做。 */
    fun cancelFramePixels(token: Any?) {
        synchronized(readbackLock) {
            if (pendingToken === token) pendingReadback = null
        }
    }

    /** 兜底：不分请求，清空整个回读槽。 */
    fun cancelFramePixels() {
        synchronized(readbackLock) { pendingReadback = null }
    }

    @Volatile
    private var pendingMaxEdge: Int = 96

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
            pendingToken = null
            pending
        }
        if (readback != null) {
            readbackPixels(readback)
        }
    }

    /**
     * 按目标尺寸逐行回读，输出与屏幕显示**朝向一致**的像素。
     *
     * 行序：着色器把相机画面按屏幕朝向画进 viewport（[texMatrix] 已含必要的翻转），
     * 所以 viewport 的第 0 行就是屏幕最上面一行。但 `glReadPixels` 的原点在**左下角**，
     * y=0 是屏幕最底下那一行——因此输出的第 y 行要读 GL 的第 (h−1−y) 行。
     *
     * 这一点对场景识别无所谓（只统计亮度与色彩），但对姿势检测是硬性的：
     * 行序一旦颠倒，人就是头朝下的，模板永远对不上。
     *
     * 列序：GL 的 x 轴从左到右，与屏幕一致，不需要翻转。
     */
    private fun readbackPixels(onReady: (IntArray, Int, Int) -> Unit) {
        val srcW = viewportW
        val srcH = viewportH
        if (srcW <= 0 || srcH <= 0) return
        val scale = minOf(1f, pendingMaxEdge.toFloat() / max(srcW, srcH))
        val w = (srcW * scale).toInt().coerceAtLeast(8)
        val h = (srcH * scale).toInt().coerceAtLeast(8)
        val rowBytes = srcW * 4
        val row = ByteBuffer.allocateDirect(rowBytes).order(ByteOrder.nativeOrder())
        val out = IntArray(w * h)
        val ok = runCatching {
            for (y in 0 until h) {
                val glY = readbackSourceRow(y, h, srcH)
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
        activeSurface?.release()
        activeSurface = null
        super.onDetachedFromWindow()
    }

    companion object {
        /**
         * 回读最长边上限。逐行 `glReadPixels` 在 GL 线程上做，行数越多越耗时；
         * 256 足够让 3.5% 肩宽（约 9 px）被看清，同时一帧只读 256 行。
         */
        const val MAX_READBACK_EDGE: Int = 256

        /**
         * 输出位图的第 [y] 行（自上而下，共 [h] 行）应该读 viewport 的哪一行。
         *
         * `glReadPixels` 原点在左下角，所以屏幕上的第 0 行对应 GL 的最底行，
         * 屏幕上的最后一行对应 GL 的第 0 行。纯函数，便于单测锁住行序。
         */
        fun readbackSourceRow(y: Int, h: Int, srcH: Int): Int {
            if (h <= 0 || srcH <= 0) return 0
            return ((h - 1 - y) * srcH / h).coerceIn(0, srcH - 1)
        }
    }
}
