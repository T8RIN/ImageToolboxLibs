#include <jni.h>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <memory>
#include <vector>
#include <android/log.h>
#include <android/bitmap.h>

#include "qoi.h"
#include "../../../../EncodingInterruption.h"

jobject createBitmap(JNIEnv *env, const uint8_t *source, int width, int height) {
    jclass bitmapConfig = env->FindClass("android/graphics/Bitmap$Config");
    jfieldID rgba8888FieldID = env->GetStaticFieldID(bitmapConfig, "ARGB_8888",
                                                     "Landroid/graphics/Bitmap$Config;");
    jobject rgba8888Obj = env->GetStaticObjectField(bitmapConfig, rgba8888FieldID);

    jclass bitmapClass = env->FindClass("android/graphics/Bitmap");

    jmethodID createBitmapMethodID = env->GetStaticMethodID(bitmapClass, "createBitmap",
                                                            "(IILandroid/graphics/Bitmap$Config;)Landroid/graphics/Bitmap;");
    jobject resultBitmap = env->CallStaticObjectMethod(bitmapClass, createBitmapMethodID,
                                                       static_cast<jint>(width),
                                                       static_cast<jint>(height), rgba8888Obj);

    if (!resultBitmap) return nullptr;

    AndroidBitmapInfo info;
    void *pixels;
    int lock;

    lock = AndroidBitmap_getInfo(env, resultBitmap, &info);
    if (lock != ANDROID_BITMAP_RESULT_SUCCESS) return nullptr;

    lock = AndroidBitmap_lockPixels(env, resultBitmap, &pixels);
    if (lock != ANDROID_BITMAP_RESULT_SUCCESS) return nullptr;

    const size_t rowSize = static_cast<size_t>(width) * 4;
    auto *destination = static_cast<uint8_t *>(pixels);
    for (int row = 0; row < height; ++row) {
        if (EncodingInterruption::currentRequested()) break;
        memcpy(destination + row * static_cast<size_t>(info.stride), source + row * rowSize, rowSize);
    }

    lock = AndroidBitmap_unlockPixels(env, resultBitmap);
    if (lock != ANDROID_BITMAP_RESULT_SUCCESS) return nullptr;

    return resultBitmap;
}

extern "C"
JNIEXPORT jbyteArray JNICALL
Java_com_t8rin_qoi_1coder_QOIEncoder_encodeQOIBitmap(JNIEnv *env, jobject thiz, jobject bitmap) {
    EncodingInterruption interruption(env);
    if (env->ExceptionCheck() || interruption.throwIfRequested()) return nullptr;

    AndroidBitmapInfo info;
    if (AndroidBitmap_getInfo(env, bitmap, &info) < 0) {
        return nullptr;
    }

    struct Scanline {
        JNIEnv *env;
        jobject bitmap;
        jmethodID getPixels;
        jintArray scanline;
        std::vector<jint> argb;
        std::vector<unsigned char> rgba;
        EncodingInterruption &interruption;
    };
    const auto width = static_cast<jint>(info.width);
    jclass bitmapClass = env->GetObjectClass(bitmap);
    jmethodID getPixels = env->GetMethodID(bitmapClass, "getPixels", "([IIIIIII)V");
    jintArray scanline = env->NewIntArray(width);
    if (!getPixels || !scanline) return nullptr;
    Scanline context{env, bitmap, getPixels, scanline, std::vector<jint>(width),
                     std::vector<unsigned char>(static_cast<size_t>(width) * 4), interruption};
    int encoded_qoi_size;
    const qoi_desc description{info.width, info.height, 4, QOI_SRGB};
    void *bytes = qoi_encode_rows(
            &description, &encoded_qoi_size,
            [](void *input, unsigned y) -> const unsigned char * {
                auto &row = *static_cast<Scanline *>(input);
                if (row.interruption.requested()) return nullptr;
                const auto width = static_cast<jint>(row.argb.size());
                row.env->CallVoidMethod(row.bitmap, row.getPixels, row.scanline, 0, width, 0,
                                         static_cast<jint>(y), width, 1);
                if (row.env->ExceptionCheck()) return nullptr;
                row.env->GetIntArrayRegion(row.scanline, 0, width, row.argb.data());
                if (row.env->ExceptionCheck()) return nullptr;
                size_t offset = 0;
                for (uint32_t pixel : row.argb) {
                    const uint32_t alpha = pixel >> 24;
                    // Preserve the channel layout of files written by previous app versions.
                    row.rgba[offset++] = ((((pixel >> 16) & 255) * alpha) + 127) / 255;
                    row.rgba[offset++] = ((((pixel >> 8) & 255) * alpha) + 127) / 255;
                    row.rgba[offset++] = (((pixel & 255) * alpha) + 127) / 255;
                    row.rgba[offset++] = alpha;
                }
                return row.rgba.data();
            },
            &context,
            [](void *input) { return static_cast<Scanline *>(input)->interruption.requested(); });

    if (interruption.throwIfRequested() || !bytes) {
        free(bytes);
        return nullptr;
    }
    jbyteArray ret = env->NewByteArray(encoded_qoi_size);
    if (ret) {
        env->SetByteArrayRegion(ret, 0, encoded_qoi_size, reinterpret_cast<jbyte *>(bytes));
    }
    free(bytes);

    return ret;
}
extern "C"
JNIEXPORT jobject JNICALL
Java_com_t8rin_qoi_1coder_QOIDecoder_decodeQOIByteArray(JNIEnv *env, jobject thiz,
                                                        jbyteArray data) {
    EncodingInterruption interruption(env);
    if (interruption.throwIfRequested()) return nullptr;
    if (!data) return nullptr;
    jint size = env->GetArrayLength(data);
    jbyte *dataArray = env->GetByteArrayElements(data, nullptr);
    if (!dataArray) return nullptr;

    qoi_desc info{};
    std::unique_ptr<void, decltype(&free)> pixels(qoi_decode_interruptible(
            dataArray, size, &info, 4,
            [](void *context) {
                return static_cast<EncodingInterruption *>(context)->requested();
            }, &interruption), free);
    env->ReleaseByteArrayElements(data, dataArray, JNI_ABORT);
    if (interruption.throwIfRequested() || !pixels) return nullptr;

    jobject bitmap = createBitmap(env, static_cast<const uint8_t *>(pixels.get()), info.width, info.height);
    return interruption.throwIfRequested() ? nullptr : bitmap;
}