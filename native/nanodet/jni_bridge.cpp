#include <jni.h>
#include <android/asset_manager_jni.h>
#include <string>
#include <cstdio>
#include "NanoDet.h"

static NanoDet* g_detector = nullptr;

extern "C" JNIEXPORT jboolean JNICALL
Java_app_buddy_assistant_NanoDetVision_nativeInit(JNIEnv* env, jclass, jobject assets) {
    if (g_detector) return JNI_TRUE;
    AAssetManager* manager = AAssetManager_fromJava(env, assets);
    if (!manager) return JNI_FALSE;
    g_detector = new NanoDet(manager, "nanodet.param", "nanodet.bin", false);
    return g_detector ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_app_buddy_assistant_NanoDetVision_nativeDetect(JNIEnv* env, jclass, jobject bitmap,
                                                    jfloat threshold, jfloat nmsThreshold) {
    if (!g_detector || !bitmap) return nullptr;
    std::vector<BoxInfo> boxes = g_detector->detect(env, bitmap, threshold, nmsThreshold);
    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray output = env->NewObjectArray(static_cast<jsize>(boxes.size()), stringClass, nullptr);
    if (!output) return nullptr;
    for (jsize i = 0; i < static_cast<jsize>(boxes.size()); ++i) {
        const BoxInfo& box = boxes[static_cast<size_t>(i)];
        std::string label = box.label >= 0 && box.label < static_cast<int>(g_detector->labels.size())
                ? g_detector->labels[box.label] : "objeto";
        char buffer[256];
        std::snprintf(buffer, sizeof(buffer), "%s|%.4f|%.1f|%.1f|%.1f|%.1f",
                      label.c_str(), box.score, box.x1, box.y1, box.x2, box.y2);
        jstring value = env->NewStringUTF(buffer);
        env->SetObjectArrayElement(output, i, value);
        env->DeleteLocalRef(value);
    }
    return output;
}
