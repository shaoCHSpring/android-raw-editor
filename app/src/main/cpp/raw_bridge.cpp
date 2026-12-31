// ============================================================
// Canon RAW 编辑器 —— JNI 桥接层
// 封装 libraw：打开文件 / 读取信息 / 提取缩略图 / 解码为 16bit sRGB
// 与 com.raweditor.app.data.RawBridge (Kotlin) 一一对应
// ============================================================

#include <jni.h>
#include <cstring>
#include <cmath>
#include <map>
#include <mutex>
#include <string>
#include <vector>

#include "libraw/libraw.h"

static thread_local std::string g_lastError;

// 每个句柄最近一次 nativeProcessToBuffer 的解码结果（供按行带读）。
// 注意：不同句柄可能在不同线程并发调用，用互斥锁保护。
static std::map<jlong, libraw_processed_image_t *> g_processed;
static std::mutex g_processedMutex;

static void setError(const std::string &msg) { g_lastError = msg; }

static void decodeError(int result) {
    switch (result) {
    case LIBRAW_FILE_UNSUPPORTED:
    case LIBRAW_NOT_IMPLEMENTED:
        setError("未识别为可解码的 RAW，请确认相机型号和压缩方式。可尝试无损 RAW 或无损 DNG");
        break;
    case LIBRAW_IO_ERROR:
    case LIBRAW_INPUT_CLOSED:
        setError("读取失败，文件可能不完整、格式不匹配或读卡器已断开");
        break;
    case LIBRAW_TOO_BIG:
    case LIBRAW_UNSUFFICIENT_MEMORY:
    case LIBRAW_MEMPOOL_OVERFLOW:
        setError("图像尺寸过大或内存不足，请关闭其他应用后重试");
        break;
    default:
        setError("无法解析原片，可能是压缩方式不兼容或数据不完整");
    }
}

static LibRaw *handleOf(jlong h) { return reinterpret_cast<LibRaw *>(h); }

#include <unistd.h>
#include <sys/stat.h>
#include <memory>

// Duplicate the already authorized descriptor. Reopening its path can be denied by scoped storage.
class CardStream final : public LibRaw_bigfile_datastream {
public:
    explicit CardStream(int fd) : LibRaw_bigfile_datastream("") {
        struct stat st{};
        f = nullptr;
        _fsize = 0;
        if (fstat(fd, &st) || st.st_size <= 0 || lseek(fd, 0, SEEK_SET) < 0) return;
        int owned = dup(fd);
        if (owned < 0) return;
        f = fdopen(owned, "rb");
        if (!f) close(owned);
        else _fsize = st.st_size;
    }
};

class CardRaw final : public LibRaw {
public:
    CardStream stream;
    explicit CardRaw(int fd) : stream(fd) {}
    ~CardRaw() override { recycle(); }
};

extern "C" {
JNIEXPORT jlong JNICALL
Java_com_raweditor_app_data_RawBridge_nativeCard(JNIEnv *, jobject, jint fd) {
    try {
        auto raw = std::make_unique<CardRaw>(fd);
        if (!raw->stream.valid()) { decodeError(LIBRAW_IO_ERROR); return 0; }
        const int status = raw->open_datastream(&raw->stream);
        if (status != LIBRAW_SUCCESS) { decodeError(status); return 0; }
        return reinterpret_cast<jlong>(static_cast<LibRaw *>(raw.release()));
    } catch (...) { decodeError(LIBRAW_DATA_ERROR); return 0; }
}

JNIEXPORT jboolean JNICALL
Java_com_raweditor_app_data_RawBridge_nativeUnpackCard(JNIEnv *, jobject, jlong handle) {
    auto *raw = handleOf(handle);
    const int status = raw ? raw->unpack() : LIBRAW_INPUT_CLOSED;
    if (status != LIBRAW_SUCCESS) decodeError(status);
    return status == LIBRAW_SUCCESS;
}


// ------------------------------------------------------------
// nativeOpen: 打开文件 + unpack（解包元数据与原始数据索引）
// 成功返回句柄，失败返回 0
// ------------------------------------------------------------
JNIEXPORT jlong JNICALL
Java_com_raweditor_app_data_RawBridge_nativeOpen(JNIEnv *env, jobject, jstring path) {
    g_lastError.clear();
    const char *cpath = env->GetStringUTFChars(path, nullptr);
    if (!cpath) {
        setError("路径参数无效");
        return 0;
    }

    LibRaw *raw = new LibRaw();
    int status = raw->open_file(cpath);
    if (status != LIBRAW_SUCCESS) {
        decodeError(status);
        delete raw;
        env->ReleaseStringUTFChars(path, cpath);
        return 0;
    }
    status = raw->unpack();
    if (status != LIBRAW_SUCCESS) {
        decodeError(status);
        raw->recycle();
        delete raw;
        env->ReleaseStringUTFChars(path, cpath);
        return 0;
    }
    env->ReleaseStringUTFChars(path, cpath);
    return reinterpret_cast<jlong>(raw);
}

// ------------------------------------------------------------
// nativeGetInfo: [宽, 高, 旋转标记, ISO, 快门毫秒, 焦距x10, 通道数]
// ------------------------------------------------------------
JNIEXPORT jintArray JNICALL
Java_com_raweditor_app_data_RawBridge_nativeGetInfo(JNIEnv *env, jobject, jlong handle) {
    LibRaw *raw = handleOf(handle);
    if (!raw) {
        setError("无效句柄");
        return nullptr;
    }
    jint data[10] = {
        static_cast<jint>(raw->imgdata.sizes.width),
        static_cast<jint>(raw->imgdata.sizes.height),
        static_cast<jint>(raw->imgdata.sizes.flip),
        static_cast<jint>(raw->imgdata.other.iso_speed),
        static_cast<jint>(raw->imgdata.other.shutter * 1000.0f),
        static_cast<jint>(raw->imgdata.other.focal_len * 10.0f),
        static_cast<jint>(raw->imgdata.idata.colors),
        static_cast<jint>(raw->imgdata.other.timestamp),
        static_cast<jint>(raw->imgdata.other.aperture * 100.0f + 0.5f),
        static_cast<jint>(raw->imgdata.other.shutter * 1000000.0f + 0.5f),
    };
    jintArray arr = env->NewIntArray(10);
    if (arr) env->SetIntArrayRegion(arr, 0, 10, data);
    return arr;
}

JNIEXPORT jbyteArray JNICALL
Java_com_raweditor_app_data_RawBridge_nativeEquipment(JNIEnv *env, jobject, jlong handle) {
    LibRaw *raw = handleOf(handle);
    if (!raw) return nullptr;
    const auto &d = raw->imgdata;
    std::string result;
    auto append = [&](const char *s, size_t capacity) {
        result.append(s, strnlen(s, capacity));
        result.push_back(0);
    };
    append(d.idata.make, sizeof(d.idata.make));
    append(d.idata.model, sizeof(d.idata.model));
    append(d.lens.Lens, sizeof(d.lens.Lens));
    append(d.idata.normalized_make, sizeof(d.idata.normalized_make));
    append(d.idata.normalized_model, sizeof(d.idata.normalized_model));
    append(d.lens.makernotes.Lens, sizeof(d.lens.makernotes.Lens));
    append(d.lens.LensMake, sizeof(d.lens.LensMake));
    auto bytes = env->NewByteArray(result.size());
    if (bytes) env->SetByteArrayRegion(bytes, 0, result.size(),
        reinterpret_cast<const jbyte *>(result.data()));
    return bytes;
}

// ------------------------------------------------------------
// nativeGetThumbnail: 提取内嵌 JPEG 缩略图原始字节
// ------------------------------------------------------------
JNIEXPORT jbyteArray JNICALL
Java_com_raweditor_app_data_RawBridge_nativeGetThumbnail(JNIEnv *env, jobject, jlong handle) {
    LibRaw *raw = handleOf(handle);
    if (!raw) {
        setError("无效句柄");
        return nullptr;
    }
    g_lastError.clear();
    if (raw->unpack_thumb() != LIBRAW_SUCCESS) {
        setError("该文件没有内嵌 JPEG 缩略图");
        return nullptr;
    }
    int erc = 0;
    libraw_processed_image_t *img = raw->dcraw_make_mem_thumb(&erc);
    if (!img || erc != LIBRAW_SUCCESS) {
        if (img) LibRaw::dcraw_clear_mem(img);
        setError("缩略图生成失败");
        return nullptr;
    }
    jbyteArray out = nullptr;
    if (img->type == LIBRAW_IMAGE_JPEG && img->data && img->data_size > 0) {
        out = env->NewByteArray(static_cast<jsize>(img->data_size));
        if (out) {
            env->SetByteArrayRegion(out, 0, static_cast<jsize>(img->data_size),
                                    reinterpret_cast<const jbyte *>(img->data));
        }
    } else {
        setError("内嵌缩略图不是 JPEG 格式");
    }
    LibRaw::dcraw_clear_mem(img);
    return out;
}

// ------------------------------------------------------------
// nativeProcessToBuffer: 去马赛克 + 白平衡 + 高光恢复。
// 解码结果保存在 native 侧（按句柄缓存），返回 [宽, 高]。
// 随后用 nativeReadRows 按行带取数据、nativeFreeProcessed 释放。
// libraw 已在输出时应用旋转标记（竖拍照片已直立、宽高已互换）。
// ------------------------------------------------------------
JNIEXPORT jintArray JNICALL
Java_com_raweditor_app_data_RawBridge_nativeProcessToBuffer(JNIEnv *env, jobject, jlong handle,
                                                            jboolean halfSize, jboolean useCameraWb,
                                                            jfloatArray wbMul, jint highlight) {
    LibRaw *raw = handleOf(handle);
    if (!raw) {
        setError("无效句柄");
        return nullptr;
    }
    g_lastError.clear();

    // 相机模式清除上次的手动增益；手动模式保留 Bayer 的两路绿色。
    jfloat mul[4] = {};
    if (!useCameraWb) {
        if (!wbMul || env->GetArrayLength(wbMul) != 4) {
            setError("白平衡需要四通道增益");
            return nullptr;
        }
        env->GetFloatArrayRegion(wbMul, 0, 4, mul);
    }

    // Prefer the recorded balance; incomplete multipliers can produce a severe cast.
    const auto &data = raw->imgdata;
    const auto &gain = data.color.cam_mul;
    bool recorded = true;
    for (int i=0; i < 3; ++i)
        recorded = recorded && std::isfinite(gain[i]) && gain[i] > 0.f;
    const bool autoFallback = useCameraWb && !recorded && data.idata.colors == 3
        && !data.color.as_shot_wb_applied;
    raw->imgdata.params.use_auto_wb = autoFallback ? 1 : 0;
    raw->imgdata.params.use_camera_wb = useCameraWb && !autoFallback ? 1 : 0;
    // Three-pass interpolation for full resolution X-Trans. Other sensors retain the camera default.
    raw->imgdata.params.user_qual = !halfSize && data.idata.filters == LIBRAW_XTRANS ? 3 : -1;
    raw->imgdata.params.use_camera_matrix = 1;
    for (int c = 0; c < 4; c++) raw->imgdata.params.user_mul[c] = mul[c];
    raw->imgdata.params.half_size = halfSize ? 1 : 0;
    raw->imgdata.params.highlight = highlight;
    raw->imgdata.params.output_color = 1; // sRGB
    raw->imgdata.params.output_bps = 16;
    raw->imgdata.params.no_auto_bright = 1; // 曝光等由上层控制

    const int status = raw->dcraw_process();
    if (status != LIBRAW_SUCCESS) {
        decodeError(status);
        return nullptr;
    }
    int erc = 0;
    libraw_processed_image_t *img = raw->dcraw_make_mem_image(&erc);
    if (!img || erc != LIBRAW_SUCCESS) {
        if (img) LibRaw::dcraw_clear_mem(img);
        setError("输出图像生成失败");
        return nullptr;
    }
    if (!(img->type == LIBRAW_IMAGE_BITMAP && img->bits == 16 && img->colors == 3 && img->data)) {
        LibRaw::dcraw_clear_mem(img);
        setError("输出图像格式异常");
        return nullptr;
    }

    {
        std::lock_guard<std::mutex> lock(g_processedMutex);
        auto it = g_processed.find(handle);
        if (it != g_processed.end() && it->second) LibRaw::dcraw_clear_mem(it->second);
        g_processed[handle] = img;
    }

    jint dims[2] = {static_cast<jint>(img->width), static_cast<jint>(img->height)};
    jintArray arr = env->NewIntArray(2);
    if (arr) env->SetIntArrayRegion(arr, 0, 2, dims);
    return arr;
}

// ------------------------------------------------------------
// nativeReadRows: 把解码结果中 [startRow, startRow+rowCount) 行的
// 16bit 交织 RGB 拷贝到 dst（从 dst[0] 开始）。返回拷贝的元素个数，失败返回 -1。
// ------------------------------------------------------------
JNIEXPORT jint JNICALL
Java_com_raweditor_app_data_RawBridge_nativeReadRows(JNIEnv *env, jobject, jlong handle,
                                                     jintArray dst, jint startRow, jint rowCount) {
    std::lock_guard<std::mutex> lock(g_processedMutex);
    auto it = g_processed.find(handle);
    if (it == g_processed.end() || !it->second) {
        setError("没有可读取的解码数据");
        return -1;
    }
    libraw_processed_image_t *img = it->second;
    const jsize w = static_cast<jsize>(img->width);
    const jsize h = static_cast<jsize>(img->height);
    jsize start = static_cast<jsize>(startRow);
    jsize rows = static_cast<jsize>(rowCount);
    if (startRow < 0 || rowCount <= 0) return 0;
    if (start >= h) return 0;
    if (start + rows > h) rows = h - start;
    const jsize count = rows * w * 3;
    const jsize offset = start * w * 3;
    if (env->GetArrayLength(dst) < count) {
        setError("目标数组太小");
        return -1;
    }
    const unsigned short *src = reinterpret_cast<const unsigned short *>(img->data);
    std::vector<jint> tmp(static_cast<size_t>(count));
    for (jsize i = 0; i < count; i++) tmp[static_cast<size_t>(i)] = static_cast<jint>(src[offset + i]);
    env->SetIntArrayRegion(dst, 0, count, tmp.data());
    return static_cast<jint>(count);
}

// ------------------------------------------------------------
// nativeFreeProcessed: 释放句柄对应的解码结果（不关闭文件句柄）
// ------------------------------------------------------------
JNIEXPORT void JNICALL
Java_com_raweditor_app_data_RawBridge_nativeFreeProcessed(JNIEnv *, jobject, jlong handle) {
    std::lock_guard<std::mutex> lock(g_processedMutex);
    auto it = g_processed.find(handle);
    if (it != g_processed.end()) {
        if (it->second) LibRaw::dcraw_clear_mem(it->second);
        g_processed.erase(it);
    }
}

// ------------------------------------------------------------
// ------------------------------------------------------------
// 相机模式首次处理后读取实际应用的增益，含 LibRaw 的自动回退。
// ------------------------------------------------------------
JNIEXPORT jfloatArray JNICALL
Java_com_raweditor_app_data_RawBridge_nativeGetCameraWb(JNIEnv *env, jobject, jlong handle) {
    LibRaw *raw = handleOf(handle);
    if (!raw) {
        setError("无效句柄");
        return nullptr;
    }
    jfloat out[4] = {1.0f, 1.0f, 1.0f, 1.0f};
    for (int c = 0; c < 4; c++) {
        const float m = raw->imgdata.color.pre_mul[c];
        out[c] = std::isfinite(m) && m > 0.0f ? m : (c == 3 ? out[1] : 1.0f);
    }
    jfloatArray arr = env->NewFloatArray(4);
    if (arr) env->SetFloatArrayRegion(arr, 0, 4, out);
    return arr;
}

JNIEXPORT jstring JNICALL
Java_com_raweditor_app_data_RawBridge_nativeGetLastError(JNIEnv *env, jobject) {
    return env->NewStringUTF(g_lastError.c_str());
}

JNIEXPORT void JNICALL
Java_com_raweditor_app_data_RawBridge_nativeFree(JNIEnv *, jobject, jlong handle) {
    {
        std::lock_guard<std::mutex> lock(g_processedMutex);
        auto it = g_processed.find(handle);
        if (it != g_processed.end()) {
            if (it->second) LibRaw::dcraw_clear_mem(it->second);
            g_processed.erase(it);
        }
    }
    LibRaw *raw = handleOf(handle);
    if (raw) {
        raw->recycle();
        delete raw;
    }
}

} // extern "C"
