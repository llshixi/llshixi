package com.kira.blurunlock;

import android.content.Context;
import android.content.res.Configuration;
import android.util.Log;
import android.view.View;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class Hook implements IXposedHookLoadPackage {
    private static final String TAG = "BlurUnlock";
    private static final String CLS_BLUR = "com.miui.systemui.util.MiBlurCompat";
    private static final int FORCE_RADIUS = 4;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) {
        if (!"com.android.systemui".equals(lp.packageName)) return;
        XposedBridge.log(TAG + ": loaded in SystemUI");
        ClassLoader cl = lp.classLoader;
        hookCompatRadiusDiagnose(cl);
        hookBoolVerbose(cl, "getBackgroundBlurOpened", Context.class);
        hookBoolVerbose(cl, "getBackgroundBlurOpened", Configuration.class);
        hookBoolVerbose(cl, "getPassWindowBlurEnabledCompat", View.class);
    }

    private void hookCompatRadiusDiagnose(ClassLoader cl) {
        try {
            XposedHelpers.findAndHookMethod(CLS_BLUR, cl, "setMiBackgroundBlurRadiusCompat",
                    int.class, View.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    XposedBridge.log(TAG + ": compat radius called " + p.args[0]
                            + " view=" + (p.args[1] == null ? "null" : p.args[1].getClass().getName()));
                    XposedBridge.log(TAG + ": compat stack:
"
                            + Log.getStackTraceString(new Throwable()));
                }

                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    Throwable t = p.getThrowable();
                    if (t != null) {
                        XposedBridge.log(TAG + ": compat THREW: " + t);
                        XposedBridge.log(TAG + ": compat threw stack:
"
                                + Log.getStackTraceString(t));
                    } else {
                        XposedBridge.log(TAG + ": compat returned normally");
                    }
                }
            });
            XposedBridge.log(TAG + ": hooked setMiBackgroundBlurRadiusCompat (diagnose)");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook compat radius fail: " + t);
        }
    }

    private void hookBoolVerbose(ClassLoader cl, String name, Class<?> arg) {
        try {
            XposedHelpers.findAndHookMethod(CLS_BLUR, cl, name, arg, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    Object r = p.getResult();
                    Throwable t = p.getThrowable();
                    if (t != null) {
                        XposedBridge.log(TAG + ": " + name + "(" + arg.getSimpleName()
                                + ") THREW: " + t);
                        return;
                    }
                    if (r instanceof Boolean && !((Boolean) r)) {
                        p.setResult(true);
                        XposedBridge.log(TAG + ": " + name + "(" + arg.getSimpleName()
                                + ") false->true");
                    }
                }
            });
            XposedBridge.log(TAG + ": hooked " + name + "(" + arg.getSimpleName() + ")");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook " + name + " fail: " + t);
        }
    }
}
