// Low-latency clip player built on Oboe (C++).
#include <jni.h>
#include <oboe/Oboe.h>
#include <atomic>
#include <memory>
#include <mutex>
#include <vector>
#include <cstdint>

class Engine : public oboe::AudioStreamDataCallback {
public:
    bool load(const int16_t *data, size_t count, int rate) {
        std::lock_guard<std::mutex> lk(mtx_);
        pcm_.assign(data, data + count);
        pos_ = 0;
        playing_ = false;
        if (stream_ && rate_ == rate) return true;
        closeStream();
        rate_ = rate;
        oboe::AudioStreamBuilder b;
        b.setDirection(oboe::Direction::Output)
         ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
         ->setSharingMode(oboe::SharingMode::Shared)
         ->setFormat(oboe::AudioFormat::Float)
         ->setChannelCount(1)
         ->setSampleRate(rate)
         ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium)
         ->setUsage(oboe::Usage::Media)
         ->setDataCallback(this);
        if (b.openStream(stream_) != oboe::Result::OK) return false;
        return stream_->requestStart() == oboe::Result::OK;
    }

    void play(bool loop) { std::lock_guard<std::mutex> lk(mtx_); pos_ = 0; loop_ = loop; playing_ = !pcm_.empty(); }
    void stop() { playing_ = false; }
    void setVolume(float v) { volume_ = v; }
    bool isPlaying() const { return playing_; }

    void release() {
        std::lock_guard<std::mutex> lk(mtx_);
        playing_ = false;
        closeStream();
        pcm_.clear();
    }

    oboe::DataCallbackResult onAudioReady(oboe::AudioStream *, void *audioData, int32_t numFrames) override {
        auto *out = static_cast<float *>(audioData);
        std::unique_lock<std::mutex> lk(mtx_, std::try_to_lock);
        if (!lk.owns_lock() || !playing_ || pcm_.empty()) {
            for (int i = 0; i < numFrames; ++i) out[i] = 0.f;
            return oboe::DataCallbackResult::Continue;
        }
        const float g = volume_.load() / 32768.f;
        for (int i = 0; i < numFrames; ++i) {
            if (pos_ >= pcm_.size()) {
                if (loop_) pos_ = 0; else { playing_ = false; out[i] = 0.f; continue; }
            }
            out[i] = pcm_[pos_++] * g;
        }
        return oboe::DataCallbackResult::Continue;
    }

private:
    void closeStream() {
        if (stream_) { stream_->stop(); stream_->close(); stream_.reset(); }
    }
    std::mutex mtx_;
    std::shared_ptr<oboe::AudioStream> stream_;
    std::vector<int16_t> pcm_;
    size_t pos_ = 0;
    int rate_ = 0;
    bool loop_ = false;
    std::atomic<bool> playing_{false};
    std::atomic<float> volume_{1.0f};
};

static Engine gEngine;

extern "C" {
JNIEXPORT jboolean JNICALL
Java_com_example_gamesoundboard_NativeEngine_load(JNIEnv *env, jobject, jshortArray arr, jint rate) {
    jsize n = env->GetArrayLength(arr);
    jshort *p = env->GetShortArrayElements(arr, nullptr);
    bool ok = gEngine.load(reinterpret_cast<int16_t *>(p), n, rate);
    env->ReleaseShortArrayElements(arr, p, JNI_ABORT);
    return ok;
}
JNIEXPORT void JNICALL Java_com_example_gamesoundboard_NativeEngine_play(JNIEnv *, jobject, jboolean loop) { gEngine.play(loop); }
JNIEXPORT void JNICALL Java_com_example_gamesoundboard_NativeEngine_stop(JNIEnv *, jobject) { gEngine.stop(); }
JNIEXPORT void JNICALL Java_com_example_gamesoundboard_NativeEngine_setVolume(JNIEnv *, jobject, jfloat v) { gEngine.setVolume(v); }
JNIEXPORT void JNICALL Java_com_example_gamesoundboard_NativeEngine_release(JNIEnv *, jobject) { gEngine.release(); }
}
