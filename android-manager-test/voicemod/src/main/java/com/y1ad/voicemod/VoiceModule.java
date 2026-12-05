package com.y1ad.voicemod;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.view.KeyEvent;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public final class VoiceModule implements IXposedHookLoadPackage {
    private static final String PREFS = "y1ad_voice";
    private static volatile int selected = VoiceEffect.OFF;
    private static volatile boolean loaded;
    private static final AtomicLong processed = new AtomicLong();
    private static final AtomicLong mediaRecorderStarts = new AtomicLong();
    private static final Map<AudioRecord, VoiceEffect> effects = new WeakHashMap<>();
    /** Some read overloads call each other; only the outermost one may process. */
    private static final ThreadLocal<int[]> depth = new ThreadLocal<int[]>() {
        @Override protected int[] initialValue() { return new int[1]; }
    };

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam param) {
        NativeHooks.start();
        try {
            XposedBridge.hookAllMethods(AudioRecord.class, "read", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    depth.get()[0]++;
                }

                @Override protected void afterHookedMethod(MethodHookParam p) {
                    if (--depth.get()[0] > 0 || p.hasThrowable()) return;
                    int count = (Integer) p.getResult();
                    if (count <= 0) return;
                    processed.incrementAndGet();
                    int mode = selected;
                    if (mode == VoiceEffect.OFF) return;
                    transform((AudioRecord) p.thisObject, p.args, count, mode);
                }
            });
        } catch (Throwable t) {
            XposedBridge.log("VoiceMod: AudioRecord hook failed: " + t);
        }
        try {
            XposedBridge.hookAllMethods(MediaRecorder.class, "start", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    mediaRecorderStarts.incrementAndGet();
                }
            });
        } catch (Throwable t) {
            XposedBridge.log("VoiceMod: MediaRecorder hook failed: " + t);
        }
        try {
            XposedBridge.hookAllMethods(Activity.class, "dispatchKeyEvent", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    KeyEvent event = (KeyEvent) p.args[0];
                    // First auto-repeat means the key is being held.
                    if (event.getKeyCode() == KeyEvent.KEYCODE_VOLUME_DOWN
                            && event.getAction() == KeyEvent.ACTION_DOWN
                            && event.getRepeatCount() == 1) {
                        showMenu((Activity) p.thisObject);
                        p.setResult(true);
                    }
                }
            });
            XposedBridge.hookAllMethods(Activity.class, "onResume", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    load((Activity) p.thisObject);
                }
            });
        } catch (Throwable t) {
            XposedBridge.log("VoiceMod: menu hook failed: " + t);
        }
    }

    private static void load(Context context) {
        if (loaded) return;
        int saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("mode", VoiceEffect.OFF);
        selected = saved >= 0 && saved < VoiceEffect.NAMES.length ? saved : VoiceEffect.OFF;
        loaded = true;
        NativeHooks.select(selected);
    }

    private static void showMenu(final Activity activity) {
        load(activity);
        new AlertDialog.Builder(activity)
                .setTitle("Modulador de voz")
                .setSingleChoiceItems(VoiceEffect.NAMES, selected, (dialog, which) -> {
                    selected = which;
                    NativeHooks.select(which);
                    activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                            .edit().putInt("mode", which).apply();
                    dialog.dismiss();
                })
                .setNegativeButton("Cerrar", null)
                .setNeutralButton("Diagnóstico", (dialog, which) -> showDiagnostics(activity))
                .show();
    }

    private static void showDiagnostics(Activity activity) {
        new AlertDialog.Builder(activity)
                .setTitle("Diagnóstico 0.2")
                .setMessage("AudioRecord: " + processed.get()
                        + "\nMediaRecorder: " + mediaRecorderStarts.get()
                        + "\n" + NativeHooks.report())
                .setPositiveButton("Cerrar", null)
                .show();
    }

    private static void transform(AudioRecord record, Object[] args, int count, int mode) {
        VoiceEffect fx;
        synchronized (effects) {
            fx = effects.get(record);
            if (fx == null) {
                fx = new VoiceEffect(record.getSampleRate(), record.getChannelCount());
                effects.put(record, fx);
            }
        }
        int encoding = record.getAudioFormat();
        Object target = args[0];
        if (target instanceof short[]) {
            short[] data = (short[]) target;
            int offset = (Integer) args[1];
            for (int i = offset; i < offset + count; i++)
                data[i] = (short) (fx.process(data[i] / 32768f, mode) * 32767);
        } else if (target instanceof float[]) {
            float[] data = (float[]) target;
            int offset = (Integer) args[1];
            for (int i = offset; i < offset + count; i++) data[i] = fx.process(data[i], mode);
        } else if (target instanceof byte[] && encoding == AudioFormat.ENCODING_PCM_16BIT) {
            ByteBuffer view = ByteBuffer.wrap((byte[]) target, (Integer) args[1], count)
                    .slice().order(ByteOrder.nativeOrder());
            pcm16(view, count, fx, mode);
        } else if (target instanceof ByteBuffer && encoding == AudioFormat.ENCODING_PCM_16BIT) {
            // Direct reads start at the buffer base and leave position unchanged.
            ByteBuffer view = ((ByteBuffer) target).duplicate();
            view.clear();
            pcm16(view.order(ByteOrder.nativeOrder()), count, fx, mode);
        }
    }

    private static void pcm16(ByteBuffer data, int bytes, VoiceEffect fx, int mode) {
        for (int i = 0; i + 1 < bytes; i += 2)
            data.putShort(i, (short) (fx.process(data.getShort(i) / 32768f, mode) * 32767));
    }
}
