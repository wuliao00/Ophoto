// Ophoto v2.3.0 RTMPose-m / YOLOX-tiny ncnn bridge.
// Two ncnn::Net instances (detector + pose) are loaded straight from AAssetManager.
// All pre/post-processing stays in Kotlin so the native layer only does tensor I/O.

#include <jni.h>
#include <android/asset_manager.h>
#include <android/asset_manager_jni.h>
#include <android/log.h>

#include <algorithm>
#include <cstring>
#include <new>

#include "gpu.h"
#include "net.h"

#define LOG_TAG "OphotoNcnn"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace {

// The YOLOX Focus stem (3x416x416 -> 12x208x208) runs in Kotlin; ncnn starts at the first Conv.
constexpr int DET_IN_W = 208;
constexpr int DET_IN_H = 208;
constexpr int DET_IN_C = 12;
constexpr int DET_IN_PLANE = DET_IN_W * DET_IN_H;
constexpr int DET_ANCHORS = 3549;
constexpr int POSE_W = 192;
constexpr int POSE_H = 256;
constexpr int POSE_PLANE = POSE_W * POSE_H;
constexpr int KPT = 17;

constexpr const char* DET_PARAM = "ai/yolox_tiny_person_416_focus.ncnn.param";
constexpr const char* DET_MODEL = "ai/yolox_tiny_person_416_focus.ncnn.bin";
constexpr const char* POSE_PARAM = "ai/rtmpose_m_body7_256x192.ncnn.param";
constexpr const char* POSE_MODEL = "ai/rtmpose_m_body7_256x192.ncnn.bin";

struct Engine {
    ncnn::Net det;
    ncnn::Net pose;
    bool vulkan_active = false;
    int gpu_count = 0;
};

bool g_gpu_checked = false;
int g_gpu_count = 0;

void ensure_gpu_instance() {
    if (g_gpu_checked) return;
    g_gpu_checked = true;
    ncnn::create_gpu_instance();
    g_gpu_count = ncnn::get_gpu_count();
    LOGI("vulkan instance ready, gpu_count=%d", g_gpu_count);
}

bool load_all(Engine* e, AAssetManager* mgr, bool vulkan, int threads, int rc[4]) {
    e->det.opt.num_threads = threads;
    e->pose.opt.num_threads = threads;
    e->det.opt.use_vulkan_compute = vulkan;
    e->pose.opt.use_vulkan_compute = vulkan;
    if (vulkan) {
        e->det.set_vulkan_device(0);
        e->pose.set_vulkan_device(0);
    }

    rc[0] = e->det.load_param(mgr, DET_PARAM);
    rc[1] = rc[0] == 0 ? e->det.load_model(mgr, DET_MODEL) : -2;
    rc[2] = e->pose.load_param(mgr, POSE_PARAM);
    rc[3] = rc[2] == 0 ? e->pose.load_model(mgr, POSE_MODEL) : -2;
    return rc[0] == 0 && rc[1] == 0 && rc[2] == 0 && rc[3] == 0;
}

void copy_planar_input(JNIEnv* env, jfloatArray input, ncnn::Mat& mat, int channels, int plane) {
    jfloat* ptr = env->GetFloatArrayElements(input, nullptr);
    if (ptr) {
        for (int c = 0; c < channels; ++c) {
            std::memcpy(mat.channel(c), ptr + static_cast<size_t>(c) * plane, static_cast<size_t>(plane) * sizeof(float));
        }
        env->ReleaseFloatArrayElements(input, ptr, JNI_ABORT);
    } else {
        std::memset(mat.data, 0, static_cast<size_t>(channels) * plane * sizeof(float));
    }
}

void copy_out(JNIEnv* env, const ncnn::Mat& src, jfloatArray dst) {
    if (!dst || src.total() <= 0) return;
    const jsize cap = env->GetArrayLength(dst);
    const int n = std::min(static_cast<int>(src.total()), static_cast<int>(cap));
    if (n <= 0) return;
    jfloat* ptr = env->GetFloatArrayElements(dst, nullptr);
    if (ptr) {
        std::memcpy(ptr, src.data, static_cast<size_t>(n) * sizeof(float));
        env->ReleaseFloatArrayElements(dst, ptr, 0);
    }
}

void fill_mat_meta(int* meta, int offset, const ncnn::Mat& m) {
    meta[offset + 0] = static_cast<int>(m.total());
    meta[offset + 1] = m.dims;
    meta[offset + 2] = m.w;
    meta[offset + 3] = m.h;
    meta[offset + 4] = m.c;
}

} // namespace

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM*, void*) {
    ensure_gpu_instance();
    return JNI_VERSION_1_6;
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_ophoto_engine_pose_NcnnPoseNative_nativeCreate(
        JNIEnv* env, jclass, jobject assetManager, jboolean useVulkan, jint threads, jintArray outInfo) {
    ensure_gpu_instance();

    int info[16] = {0};
    info[0] = useVulkan ? 1 : 0;
    info[2] = g_gpu_count;
    info[10] = threads;

    AAssetManager* mgr = AAssetManager_fromJava(env, assetManager);
    Engine* e = nullptr;
    if (mgr) {
        e = new (std::nothrow) Engine();
    }
    if (e) {
        int rc[4] = {-1, -1, -1, -1};
        bool ok = false;
        const bool want_vulkan = static_cast<bool>(useVulkan) && g_gpu_count > 0;
        if (want_vulkan) {
            info[8] = 1;
            ok = load_all(e, mgr, true, threads, rc);
            info[9] = ok ? 1 : 0;
            for (int i = 0; i < 4; ++i) info[11 + i] = rc[i];
            if (!ok) {
                e->det.clear();
                e->pose.clear();
            }
        }
        if (!ok) {
            ok = load_all(e, mgr, false, threads, rc);
            info[1] = 0;
            e->vulkan_active = false;
        } else {
            info[1] = 1;
            e->vulkan_active = true;
        }
        for (int i = 0; i < 4; ++i) info[3 + i] = rc[i];
        e->gpu_count = g_gpu_count;
        info[7] = ok ? 1 : 0;
        LOGI("create requested_vk=%d active_vk=%d gpu=%d load_rc=%d,%d,%d,%d", info[0], info[1], info[2], info[3], info[4], info[5], info[6]);
        if (!ok) {
            delete e;
            e = nullptr;
        }
    }
    if (outInfo) {
        env->SetIntArrayRegion(outInfo, 0, 16, info);
    }
    return reinterpret_cast<jlong>(e);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_ophoto_engine_pose_NcnnPoseNative_nativeDetect(
        JNIEnv* env, jclass, jlong handle, jfloatArray input, jfloatArray outBoxes, jfloatArray outScores, jintArray outMeta) {
    int meta[16] = {0};
    Engine* e = reinterpret_cast<Engine*>(handle);
    bool ok = false;
    if (e && input && env->GetArrayLength(input) >= DET_IN_C * DET_IN_PLANE) {
        ncnn::Mat in(DET_IN_W, DET_IN_H, DET_IN_C);
        copy_planar_input(env, input, in, DET_IN_C, DET_IN_PLANE);

        ncnn::Extractor ex = e->det.create_extractor();
        int r_input = ex.input("in0", in);
        ncnn::Mat boxes;
        ncnn::Mat scores;
        int r_boxes = r_input == 0 ? ex.extract("out0", boxes) : -1;
        int r_scores = r_input == 0 ? ex.extract("out1", scores) : -1;

        fill_mat_meta(meta, 0, boxes);
        fill_mat_meta(meta, 5, scores);
        meta[10] = r_input;
        meta[11] = r_boxes;
        meta[12] = r_scores;

        ok = r_input == 0 && r_boxes == 0 && r_scores == 0 && boxes.total() > 0 && scores.total() > 0;
        if (ok) {
            copy_out(env, boxes, outBoxes);
            copy_out(env, scores, outScores);
        }
    }
    if (outMeta) env->SetIntArrayRegion(outMeta, 0, 16, meta);
    return ok ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_ophoto_engine_pose_NcnnPoseNative_nativePose(
        JNIEnv* env, jclass, jlong handle, jfloatArray input, jfloatArray outX, jfloatArray outY, jintArray outMeta) {
    int meta[16] = {0};
    Engine* e = reinterpret_cast<Engine*>(handle);
    bool ok = false;
    if (e && input && env->GetArrayLength(input) >= 3 * POSE_PLANE) {
        ncnn::Mat in(POSE_W, POSE_H, 3);
        copy_planar_input(env, input, in, 3, POSE_PLANE);

        ncnn::Extractor ex = e->pose.create_extractor();
        int r_input = ex.input("in0", in);
        ncnn::Mat simccX;
        ncnn::Mat simccY;
        int r_x = r_input == 0 ? ex.extract("out0", simccX) : -1;
        int r_y = r_input == 0 ? ex.extract("out1", simccY) : -1;

        fill_mat_meta(meta, 0, simccX);
        fill_mat_meta(meta, 5, simccY);
        meta[10] = r_input;
        meta[11] = r_x;
        meta[12] = r_y;

        ok = r_input == 0 && r_x == 0 && r_y == 0 && simccX.total() == KPT * 384 && simccY.total() == KPT * 512;
        if (ok) {
            copy_out(env, simccX, outX);
            copy_out(env, simccY, outY);
        }
    }
    if (outMeta) env->SetIntArrayRegion(outMeta, 0, 16, meta);
    return ok ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_ophoto_engine_pose_NcnnPoseNative_nativeDestroy(JNIEnv*, jclass, jlong handle) {
    Engine* e = reinterpret_cast<Engine*>(handle);
    if (e) {
        e->det.clear();
        e->pose.clear();
        delete e;
    }
}
