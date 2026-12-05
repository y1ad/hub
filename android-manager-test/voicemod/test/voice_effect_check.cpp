#include <cassert>
#include <cstdio>
#include "../src/main/cpp/voice_effect.h"

int main() {
    const int rate = 48000;
    for (int channels = 1; channels <= 2; channels++) {
        for (int mode = 0; mode <= VoiceEffect::ECHO; mode++) {
            VoiceEffect fx(rate, channels);
            int crossings = 0;
            float last = 0, peak = 0;
            for (int i = 0; i < rate * 2; i++) {
                const float in = static_cast<float>(0.5 * std::sin(2 * 3.141592653589793 * 440 * i / rate));
                float out = 0;
                for (int c = 0; c < channels; c++) out = fx.process(in, mode);
                assert(std::fabs(out) <= 1.0f);
                if (mode == VoiceEffect::OFF) assert(out == in);
                peak = std::max(peak, std::fabs(out));
                if (i >= rate) {
                    if (last < 0 && out >= 0) crossings++;
                    last = out;
                }
            }
            std::printf("%dch mode %d: ~%d Hz, peak %f\n", channels, mode, crossings, peak);
            assert(peak > 0.1f);
            if (mode == VoiceEffect::DEEP) assert(crossings < 380);
            if (mode == VoiceEffect::HIGH) assert(crossings > 560);
        }
    }
    std::puts("OK");
}
