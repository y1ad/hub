package com.y1ad.voicemod;

/** Streaming PCM effects. No Android dependencies, so it can be tested on a desktop JVM. */
public final class VoiceEffect {
    public static final int OFF = 0, DEEP = 1, HIGH = 2, ROBOT = 3, ECHO = 4;
    public static final String[] NAMES = {"Normal", "Voz grave", "Voz aguda", "Robot", "Eco"};

    private final int rate, channels;
    private final float[][] ring, delay;
    private final int window;
    private int mode = OFF, writePos, delayPos, channel;
    private double phase, carrier;

    public VoiceEffect(int sampleRate, int channelCount) {
        rate = Math.max(8000, sampleRate);
        channels = Math.max(1, channelCount);
        window = rate / 25; // 40 ms pitch-shift window
        ring = new float[channels][window * 2];
        delay = new float[channels][rate / 5]; // 200 ms echo
    }

    private void reset(int newMode) {
        mode = newMode;
        writePos = delayPos = channel = 0;
        phase = carrier = 0;
        for (float[] r : ring) java.util.Arrays.fill(r, 0);
        for (float[] d : delay) java.util.Arrays.fill(d, 0);
    }

    /** Processes one interleaved sample in [-1, 1]. */
    public float process(float in, int selected) {
        if (selected != mode) reset(selected);
        if (mode == OFF) return in;
        int c = channel;
        float out = in;
        if (mode == DEEP || mode == HIGH) {
            float[] r = ring[c];
            r[writePos % r.length] = in;
            double second = (phase + 0.5) % 1.0;
            out = tap(r, phase * window) * gain(phase) + tap(r, second * window) * gain(second);
        } else if (mode == ROBOT) {
            out = (float) (in * Math.sin(carrier) * 1.4);
        } else if (mode == ECHO) {
            float[] d = delay[c];
            float echoed = d[delayPos];
            out = in * 0.75f + echoed * 0.5f;
            d[delayPos] = in + echoed * 0.35f;
        }
        if (++channel == channels) {
            channel = 0;
            writePos = (writePos + 1) % (window * 2);
            delayPos = (delayPos + 1) % delay[0].length;
            double ratio = mode == DEEP ? 0.75 : mode == HIGH ? 1.45 : 1.0;
            phase = ((phase + (1.0 - ratio) / window) % 1.0 + 1.0) % 1.0;
            carrier = (carrier + 2 * Math.PI * 70 / rate) % (2 * Math.PI);
        }
        return Math.max(-1f, Math.min(1f, out));
    }

    private static float gain(double p) {
        double s = Math.sin(Math.PI * p);
        return (float) (s * s);
    }

    private float tap(float[] r, double delaySamples) {
        double pos = writePos - delaySamples;
        while (pos < 0) pos += r.length;
        int i = (int) pos;
        float frac = (float) (pos - i);
        return r[i % r.length] * (1 - frac) + r[(i + 1) % r.length] * frac;
    }
}
