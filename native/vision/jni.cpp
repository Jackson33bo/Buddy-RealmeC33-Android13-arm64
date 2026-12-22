// JNI side of Buddy Vision (app/src/main/java/app/buddy/assistant/BuddyVision.java).
#include <android/bitmap.h>
#include <jni.h>

#include "vision.h"

static std::string str(JNIEnv *env, jstring s) {
    const char *c = env->GetStringUTFChars(s, nullptr);
    std::string out(c ? c : "");
    if (c) env->ReleaseStringUTFChars(s, c);
    return out;
}

extern "C" JNIEXPORT jlong JNICALL
Java_app_buddy_assistant_BuddyVision_nativeInit(JNIEnv *env, jclass, jstring dir, jstring langs) {
    auto *v = new buddy::Vision();
    if (!v->init(str(env, dir), str(env, langs))) {
        delete v;
        return 0;
    }
    return reinterpret_cast<jlong>(v);
}

// Returns UTF-8 bytes (not a jstring: JNI's modified UTF-8 is not what Tesseract writes).
extern "C" JNIEXPORT jbyteArray JNICALL
Java_app_buddy_assistant_BuddyVision_nativeAnalyze(JNIEnv *env, jclass, jlong handle, jobject bitmap, jboolean shapes) {
    AndroidBitmapInfo info;
    void *pixels = nullptr;
    if (!handle || AndroidBitmap_getInfo(env, bitmap, &info) != 0
        || info.format != ANDROID_BITMAP_FORMAT_RGBA_8888
        || AndroidBitmap_lockPixels(env, bitmap, &pixels) != 0) {
        return nullptr;
    }
    std::string json;
    try {
        cv::Mat rgba(static_cast<int>(info.height), static_cast<int>(info.width), CV_8UC4, pixels, info.stride);
        auto found = reinterpret_cast<buddy::Vision *>(handle)->analyze(rgba, shapes);
        json = buddy::toJson(found, static_cast<int>(info.width), static_cast<int>(info.height));
    } catch (const std::exception &) {
        json.clear();
    }
    AndroidBitmap_unlockPixels(env, bitmap);
    if (json.empty()) return nullptr;
    jbyteArray out = env->NewByteArray(static_cast<jsize>(json.size()));
    if (out) env->SetByteArrayRegion(out, 0, static_cast<jsize>(json.size()), reinterpret_cast<const jbyte *>(json.data()));
    return out;
}

extern "C" JNIEXPORT void JNICALL
Java_app_buddy_assistant_BuddyVision_nativeRelease(JNIEnv *, jclass, jlong handle) {
    delete reinterpret_cast<buddy::Vision *>(handle);
}
