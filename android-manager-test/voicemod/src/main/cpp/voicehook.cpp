// Inline hooks on the native capture APIs. AAudio audio is transformed;
// OpenSL ES recorders are only counted until we know Discord uses them.
#include <jni.h>
#include <dlfcn.h>
#include <aaudio/AAudio.h>
#include <SLES/OpenSLES.h>
#include <shadowhook.h>

#include <atomic>
#include <cstdint>
#include <map>
#include <memory>
#include <mutex>
#include <string>

#include "voice_effect.h"

namespace {

std::atomic<int> selected{VoiceEffect::OFF};
std::atomic<long> aaudioInputs{0}, aaudioReads{0}, aaudioCallbacks{0}, slRecorders{0};

std::mutex effectsLock;
std::map<AAudioStream *, std::unique_ptr<VoiceEffect>> effects;

void transform(AAudioStream *stream, void *audio, int32_t frames) {
    const int mode = selected.load();
    if (mode == VoiceEffect::OFF || audio == nullptr || frames <= 0) return;
    const int rate = AAudioStream_getSampleRate(stream);
    const int channels = AAudioStream_getChannelCount(stream);
    const aaudio_format_t format = AAudioStream_getFormat(stream);
    std::lock_guard<std::mutex> guard(effectsLock);
    auto &fx = effects[stream];
    // A closed stream's address can be reused with another configuration.
    if (!fx || fx->rate != std::max(8000, rate) || fx->channels != std::max(1, channels))
        fx.reset(new VoiceEffect(rate, channels));
    const int samples = frames * channels;
    if (format == AAUDIO_FORMAT_PCM_I16) {
        auto *data = static_cast<int16_t *>(audio);
        for (int i = 0; i < samples; i++)
            data[i] = static_cast<int16_t>(fx->process(data[i] / 32768.0f, mode) * 32767);
    } else if (format == AAUDIO_FORMAT_PCM_FLOAT) {
        auto *data = static_cast<float *>(audio);
        for (int i = 0; i < samples; i++) data[i] = fx->process(data[i], mode);
    }
}

struct Callback {
    AAudioStream_dataCallback function;
    void *user;
};

aaudio_data_callback_result_t dataProxy(AAudioStream *stream, void *user, void *audio, int32_t frames) {
    auto *callback = static_cast<Callback *>(user);
    if (AAudioStream_getDirection(stream) == AAUDIO_DIRECTION_INPUT) {
        aaudioCallbacks++;
        transform(stream, audio, frames);
    }
    return callback->function(stream, callback->user, audio, frames);
}

using SetCallback = void (*)(AAudioStreamBuilder *, AAudioStream_dataCallback, void *);
SetCallback originalSetCallback = nullptr;
void setCallbackProxy(AAudioStreamBuilder *builder, AAudioStream_dataCallback function, void *user) {
    if (function == nullptr) {
        originalSetCallback(builder, function, user);
        return;
    }
    // Lives as long as any stream built from it; a few bytes per stream.
    originalSetCallback(builder, dataProxy, new Callback{function, user});
}

using Open = aaudio_result_t (*)(AAudioStreamBuilder *, AAudioStream **);
Open originalOpen = nullptr;
aaudio_result_t openProxy(AAudioStreamBuilder *builder, AAudioStream **stream) {
    const aaudio_result_t result = originalOpen(builder, stream);
    if (result == AAUDIO_OK && AAudioStream_getDirection(*stream) == AAUDIO_DIRECTION_INPUT)
        aaudioInputs++;
    return result;
}

using Read = aaudio_result_t (*)(AAudioStream *, void *, int32_t, int64_t);
Read originalRead = nullptr;
aaudio_result_t readProxy(AAudioStream *stream, void *buffer, int32_t frames, int64_t timeout) {
    const aaudio_result_t result = originalRead(stream, buffer, frames, timeout);
    if (result > 0 && AAudioStream_getDirection(stream) == AAUDIO_DIRECTION_INPUT) {
        aaudioReads++;
        transform(stream, buffer, result);
    }
    return result;
}

using CreateRecorder = SLresult (*)(SLEngineItf, SLObjectItf *, SLDataSource *, SLDataSink *,
                                    SLuint32, const SLInterfaceID *, const SLboolean *);
CreateRecorder originalCreateRecorder = nullptr;
SLresult createRecorderProxy(SLEngineItf self, SLObjectItf *recorder, SLDataSource *source,
                             SLDataSink *sink, SLuint32 count, const SLInterfaceID *ids,
                             const SLboolean *required) {
    slRecorders++;
    return originalCreateRecorder(self, recorder, source, sink, count, ids, required);
}

// All OpenSL engines share one implementation, so a temporary engine reveals it.
void *findCreateRecorder() {
    SLObjectItf engine = nullptr;
    if (slCreateEngine(&engine, 0, nullptr, 0, nullptr, nullptr) != SL_RESULT_SUCCESS) return nullptr;
    void *address = nullptr;
    SLEngineItf itf = nullptr;
    if ((*engine)->Realize(engine, SL_BOOLEAN_FALSE) == SL_RESULT_SUCCESS &&
        (*engine)->GetInterface(engine, SL_IID_ENGINE, &itf) == SL_RESULT_SUCCESS)
        address = reinterpret_cast<void *>((*itf)->CreateAudioRecorder);
    (*engine)->Destroy(engine);
    return address;
}

std::string describe(const char *name, void *stub) {
    if (stub != nullptr) return std::string(name) + ": ok\n";
    return std::string(name) + ": " + shadowhook_to_errmsg(shadowhook_get_errno()) + "\n";
}

}  // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_y1ad_voicemod_NativeHooks_install(JNIEnv *env, jclass) {
    std::string status;
    status += describe("setDataCallback", shadowhook_hook_sym_name(
            "libaaudio.so", "AAudioStreamBuilder_setDataCallback",
            reinterpret_cast<void *>(setCallbackProxy), reinterpret_cast<void **>(&originalSetCallback)));
    status += describe("openStream", shadowhook_hook_sym_name(
            "libaaudio.so", "AAudioStreamBuilder_openStream",
            reinterpret_cast<void *>(openProxy), reinterpret_cast<void **>(&originalOpen)));
    status += describe("read", shadowhook_hook_sym_name(
            "libaaudio.so", "AAudioStream_read",
            reinterpret_cast<void *>(readProxy), reinterpret_cast<void **>(&originalRead)));
    void *address = findCreateRecorder();
    if (address == nullptr) {
        status += "OpenSL: no encontrado\n";
    } else {
        status += describe("OpenSL", shadowhook_hook_func_addr(
                address, reinterpret_cast<void *>(createRecorderProxy),
                reinterpret_cast<void **>(&originalCreateRecorder)));
    }
    return env->NewStringUTF(status.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_y1ad_voicemod_NativeHooks_setMode(JNIEnv *, jclass, jint mode) {
    selected = mode;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_y1ad_voicemod_NativeHooks_stats(JNIEnv *env, jclass) {
    const std::string text =
            "AAudio entradas: " + std::to_string(aaudioInputs.load()) +
            "\nAAudio callbacks: " + std::to_string(aaudioCallbacks.load()) +
            "\nAAudio lecturas: " + std::to_string(aaudioReads.load()) +
            "\nOpenSL grabadoras: " + std::to_string(slRecorders.load());
    return env->NewStringUTF(text.c_str());
}
