package com.kira.blurunlock;

import android.content.Context;
import android.content.res.Configuration;
import android.view.View;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class Hook implements IXposedHookLoadPackage {
    private static final String TAG = "BlurUnlock";
    private static final String CLS_BLUR = "com.miui.systemui.util.MiBlurCompat";

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) {
        if (!"com.android.systemui".equals(lp.packageName)) return;
        XposedBridge.log(TAG + ": loaded in SystemUI");
        ClassLoader cl = lp.classLoader;
        hookBool(cl, "getBackgroundBlurOpened", Context.class);
        hookBool(cl, "getBackgroundBlurOpened", Configuration.class);
        hookBool(cl, "getPassWindowBlurEnabledCompat", View.class);
        hookRadius(cl);
    }

    private void hookBool(ClassLoader cl, String name, Class<?> arg) {
        try {
            XposedHelpers.findAndHookMethod(CLS_BLUR, cl, name, arg, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    Object r = p.getResult();
                    if (r instanceof Boolean && !((Boolean) r)) {
                        p.setResult(true);
                        XposedBridge.log(TAG + ": " + name + " false->true");
                    }
                }
            });
            XposedBridge.log(TAG + ": hooked " + name + "(" + arg.getSimpleName() + ")");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook " + name + " fail: " + t);
        }
    }

    private void hookRadius(ClassLoader cl) {
        try {
            XposedHelpers.findAndHookMethod(CLS_BLUR, cl, "setMiBackgroundBlurRadiusCompat",
                    int.class, View.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    int r = (Integer) p.args[0];
                    if (r <= 0) {
                        p.args[0] = 4;
                        XposedBridge.log(TAG + ": radius " + r + "->4");
                    }
                }
            });
            XposedBridge.log(TAG + ": hooked setMiBackgroundBlurRadiusCompat");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook radius fail: " + t);
        }
    }
}
