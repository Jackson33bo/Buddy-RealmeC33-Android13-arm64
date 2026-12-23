#include <android/asset_manager_jni.h>
#include <android/bitmap.h>
#include <jni.h>
#include <cstdio>
#include "nanodet.h"

static ncnn::Net *net = nullptr;

extern "C" JNIEXPORT jboolean JNICALL
Java_app_buddy_assistant_NanoDetVision_nativeInit(JNIEnv *env, jclass, jobject assets) {
    if (net) return JNI_TRUE;
    AAssetManager *manager = AAssetManager_fromJava(env, assets);
    if (!manager) return JNI_FALSE;
    ncnn::Net *n = new ncnn::Net();
    n->opt.use_vulkan_compute = false;
    n->opt.num_threads = 2;
    if (n->load_param(manager, "nanodet.param") != 0 || n->load_model(manager, "nanodet.bin") != 0) {
        delete n;
        return JNI_FALSE;
    }
    net = n;
    return JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL
Java_app_buddy_assistant_NanoDetVision_nativeRelease(JNIEnv *, jclass) {
    delete net;
    net = nullptr;
}

// Returns "label|score|x1|y1|x2|y2" lines in the bitmap's own pixels. The bitmap is ARGB_8888.
extern "C" JNIEXPORT jobjectArray JNICALL
Java_app_buddy_assistant_NanoDetVision_nativeDetect(JNIEnv *env, jclass, jobject bitmap, jfloat threshold,
                                                    jfloat nms) {
    AndroidBitmapInfo info;
    void *pixels = nullptr;
    if (!net || AndroidBitmap_getInfo(env, bitmap, &info) != 0 || info.format != ANDROID_BITMAP_FORMAT_RGBA_8888
            || AndroidBitmap_lockPixels(env, bitmap, &pixels) != 0) return nullptr;
    float scale = 416.f / (float) (info.width > info.height ? info.width : info.height);
    int w = (int) (info.width * scale), h = (int) (info.height * scale);
    if (w < 1) w = 1;
    if (h < 1) h = 1;
    ncnn::Mat small = ncnn::Mat::from_pixels_resize((const unsigned char *) pixels, ncnn::Mat::PIXEL_RGBA2BGR,
                                                    info.width, info.height, info.stride, w, h);
    AndroidBitmap_unlockPixels(env, bitmap);
    int left = (416 - w) / 2, top = (416 - h) / 2;
    ncnn::Mat in;
    ncnn::copy_make_border(small, in, top, 416 - h - top, left, 416 - w - left, ncnn::BORDER_CONSTANT, 0.f);
    std::vector<Box> boxes = nanodet_detect(*net, in, threshold, nms);
    jobjectArray out = env->NewObjectArray((jsize) boxes.size(), env->FindClass("java/lang/String"), nullptr);
    for (size_t i = 0; out && i < boxes.size(); i++) {
        const Box &b = boxes[i];
        char line[160];
        std::snprintf(line, sizeof(line), "%s|%.3f|%.0f|%.0f|%.0f|%.0f", COCO_LABELS[b.label], b.score,
                      (b.x1 - left) / scale, (b.y1 - top) / scale, (b.x2 - left) / scale, (b.y2 - top) / scale);
        jstring s = env->NewStringUTF(line);
        env->SetObjectArrayElement(out, (jsize) i, s);
        env->DeleteLocalRef(s);
    }
    return out;
}
