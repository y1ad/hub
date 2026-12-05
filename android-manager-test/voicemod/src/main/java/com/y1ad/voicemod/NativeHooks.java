package com.y1ad.voicemod;

import com.bytedance.shadowhook.ShadowHook;

/** Loads the native capture hooks and keeps any failure visible in the diagnostics. */
final class NativeHooks {
    private static volatile boolean ready;
    private static volatile String status = "sin iniciar";

    private static native String install();
    private static native void setMode(int mode);
    private static native String stats();

    static synchronized void start() {
        if (ready) return;
        try {
            int code = ShadowHook.init(new ShadowHook.ConfigBuilder()
                    .setMode(ShadowHook.Mode.UNIQUE).build());
            if (code != 0) {
                status = "ShadowHook error " + code;
                return;
            }
            System.loadLibrary("voicehook");
            status = install();
            ready = true;
        } catch (Throwable t) {
            status = "Error nativo: " + t;
        }
    }

    static void select(int mode) {
        if (ready) setMode(mode);
    }

    static String report() {
        return ready ? stats() + "\n\n" + status : status;
    }
}
