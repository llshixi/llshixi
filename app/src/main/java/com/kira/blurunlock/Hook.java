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
    private static final String CLS_SHADE = "com.android.systemui.shade.NotificationShadeWindowView";
    private static final int FORCE_RADIUS = 4;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) {
        if (!"com.android.systemui".equals(lp.packageName)) return;
        XposedBridge.log(TAG + ": loaded in SystemUI");
        ClassLoader cl = lp.classLoader;
        hookBoolVerbose(cl, "getBackgroundBlurOpened", Context.class);
        hookBoolVerbose(cl, "getBackgroundBlurOpened", Configuration.class);
        hookBoolVerbose(cl, "getPassWindowBlurEnabledCompat", View.class);
        hookShadeRadiusAll(cl);
        hookCompatRadius(cl);
        hookBlurMode(cl);
    }

    private void hookBoolVerbose(ClassLoader cl, String name, Class<?> arg) {
        try {
            XposedHelpers.findAndHookMethod(CLS_BLUR, cl, name, arg, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    Object r = p.getResult();
                    XposedBridge.log(TAG + ": " + name + "(" + arg.getSimpleName()
                            + ") -> " + r);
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

    private void hookShadeRadiusAll(ClassLoader cl) {
        try {
            Class<?> c = XposedHelpers.findClass(CLS_SHADE, cl);
            XposedBridge.hookAllMethods(c, "setBackgroundBlurRadius", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    if (p.args != null && p.args.length > 0 && p.args[0] instanceof Integer) {
                        int r = (Integer) p.args[0];
                        XposedBridge.log(TAG + ": shade.setBackgroundBlurRadius " + r);
                        if (r <= 0) {
                            p.args[0] = FORCE_RADIUS;
                            XposedBridge.log(TAG + ": shade radius " + r + "->" + FORCE_RADIUS);
                        }
                    }
                }
            });
            XposedBridge.log(TAG + ": hooked all " + CLS_SHADE + ".setBackgroundBlurRadius");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook shade radius fail: " + t);
        }
    }

    private void hookCompatRadius(ClassLoader cl) {
        try {
            XposedHelpers.findAndHookMethod(CLS_BLUR, cl, "setMiBackgroundBlurRadiusCompat",
                    int.class, View.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    int r = (Integer) p.args[0];
                    XposedBridge.log(TAG + ": compat radius called " + r);
                    if (r <= 0) {
                        p.args[0] = FORCE_RADIUS;
                        XposedBridge.log(TAG + ": compat radius " + r + "->" + FORCE_RADIUS);
                    }
                }
            });
            XposedBridge.log(TAG + ": hooked setMiBackgroundBlurRadiusCompat");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook compat radius fail: " + t);
        }
    }

    private void hookBlurMode(ClassLoader cl) {
        try {
            XposedHelpers.findAndHookMethod(CLS_BLUR, cl, "setMiBackgroundBlurModeCompat",
                    int.class, View.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    int m = (Integer) p.args[0];
                    if (m == 0) {
                        p.args[0] = 1;
                        XposedBridge.log(TAG + ": blur mode 0->1");
                    }
                }
            });
            XposedBridge.log(TAG + ": hooked setMiBackgroundBlurModeCompat");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook blur mode fail: " + t);
        }
    }
}
