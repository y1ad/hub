import com.y1ad.voicemod.VoiceEffect;

/** Desktop check: pitch of a 440 Hz tone, output range and passthrough. */
public class VoiceEffectCheck {
    public static void main(String[] args) {
        int rate = 48000;
        for (int channels = 1; channels <= 2; channels++) {
            for (int mode = 0; mode < VoiceEffect.NAMES.length; mode++) {
                VoiceEffect fx = new VoiceEffect(rate, channels);
                int crossings = 0;
                float last = 0, peak = 0;
                for (int i = 0; i < rate * 2; i++) {
                    float in = (float) (0.5 * Math.sin(2 * Math.PI * 440 * i / rate));
                    float out = 0;
                    for (int c = 0; c < channels; c++) {
                        out = fx.process(in, mode);
                        if (mode == VoiceEffect.OFF && out != in) throw new AssertionError("passthrough");
                    }
                    if (!(Math.abs(out) <= 1f)) throw new AssertionError("range");
                    peak = Math.max(peak, Math.abs(out));
                    if (i >= rate) {
                        if (last < 0 && out >= 0) crossings++;
                        last = out;
                    }
                }
                System.out.println(channels + "ch " + VoiceEffect.NAMES[mode] + ": ~" + crossings + " Hz, pico " + peak);
                if (peak < 0.1f) throw new AssertionError("silent");
                if (mode == VoiceEffect.DEEP && !(crossings < 380)) throw new AssertionError("deep pitch");
                if (mode == VoiceEffect.HIGH && !(crossings > 560)) throw new AssertionError("high pitch");
            }
        }
        System.out.println("OK");
    }
}
