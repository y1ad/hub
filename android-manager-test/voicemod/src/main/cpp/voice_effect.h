// C++ port of VoiceEffect.java for the native capture path.
#pragma once
#include <algorithm>
#include <cmath>
#include <vector>

class VoiceEffect {
public:
    enum { OFF = 0, DEEP = 1, HIGH = 2, ROBOT = 3, ECHO = 4 };
    const int rate, channels;

    VoiceEffect(int sampleRate, int channelCount)
        : rate(std::max(8000, sampleRate)), channels(std::max(1, channelCount)),
          window(rate / 25), ring(channels, std::vector<float>(window * 2)),
          delay(channels, std::vector<float>(rate / 5)) {}

    float process(float in, int selected) {
        if (selected != mode) reset(selected);
        if (mode == OFF) return in;
        const int c = channel;
        float out = in;
        if (mode == DEEP || mode == HIGH) {
            std::vector<float> &r = ring[c];
            r[writePos % r.size()] = in;
            const double second = std::fmod(phase + 0.5, 1.0);
            out = tap(r, phase * window) * gain(phase) + tap(r, second * window) * gain(second);
        } else if (mode == ROBOT) {
            out = static_cast<float>(in * std::sin(carrier) * 1.4);
        } else if (mode == ECHO) {
            std::vector<float> &d = delay[c];
            const float echoed = d[delayPos];
            out = in * 0.75f + echoed * 0.5f;
            d[delayPos] = in + echoed * 0.35f;
        }
        if (++channel == channels) {
            channel = 0;
            writePos = (writePos + 1) % (window * 2);
            delayPos = (delayPos + 1) % static_cast<int>(delay[0].size());
            const double ratio = mode == DEEP ? 0.75 : mode == HIGH ? 1.45 : 1.0;
            phase = std::fmod(std::fmod(phase + (1.0 - ratio) / window, 1.0) + 1.0, 1.0);
            carrier = std::fmod(carrier + 2 * kPi * 70 / rate, 2 * kPi);
        }
        return std::max(-1.0f, std::min(1.0f, out));
    }

private:
    static constexpr double kPi = 3.14159265358979323846;
    const int window;
    std::vector<std::vector<float>> ring, delay;
    int mode = OFF, writePos = 0, delayPos = 0, channel = 0;
    double phase = 0, carrier = 0;

    void reset(int newMode) {
        mode = newMode;
        writePos = delayPos = channel = 0;
        phase = carrier = 0;
        for (auto &r : ring) std::fill(r.begin(), r.end(), 0.0f);
        for (auto &d : delay) std::fill(d.begin(), d.end(), 0.0f);
    }

    static float gain(double p) {
        const double s = std::sin(kPi * p);
        return static_cast<float>(s * s);
    }

    float tap(const std::vector<float> &r, double delaySamples) const {
        const int size = static_cast<int>(r.size());
        double pos = writePos - delaySamples;
        while (pos < 0) pos += size;
        const int i = static_cast<int>(pos);
        const float frac = static_cast<float>(pos - i);
        return r[i % size] * (1 - frac) + r[(i + 1) % size] * frac;
    }
};
