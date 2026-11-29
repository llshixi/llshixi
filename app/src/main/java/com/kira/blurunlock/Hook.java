package com.kira.blurunlock;

import android.os.Handler;
import android.os.Looper;
import android.view.View;
import java.lang.reflect.Method;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class Hook implements IXposedHookLoadPackage {
    private static final String TAG = "BlurUnlock";
    private static final String CLS_SHADE = "com.android.systemui.shade.NotificationShadeWindowView";
    private static final String CLS_GLASS = "com.miui.systemui.util.MiGlassCompat";
    private static final String CLS_BLUR = "com.miui.systemui.util.MiBlurCompat";

    private static final int FORCE_RADIUS = 20;
    private static final int FORCE_MATERIAL = 1;

    private static View sShadeView = null;
    private static Handler sHandler = null;
    private static int sAttempts = 0;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) {
        if (!"com.android.systemui".equals(lp.packageName)) return;
        XposedBridge.log(TAG + ": loaded in SystemUI");
        ClassLoader cl = lp.classLoader;
        hookShadeCtor(cl);
        hookGlassCompat(cl);
        hookMaterial(cl);
    }

    private void hookShadeCtor(ClassLoader cl) {
        try {
            Class<?> c = XposedHelpers.findClass(CLS_SHADE, cl);
            XposedBridge.hookAllConstructors(c, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    try {
                        sShadeView = (View) p.thisObject;
                        XposedBridge.log(TAG + ": captured shade view");
                        if (sHandler == null) sHandler = new Handler(Looper.getMainLooper());
                        sAttempts = 0;
                        sHandler.postDelayed(new Runnable() {
                            public void run() { applyBlurToShade(); }
                        }, 1200);
                    } catch (Throwable t) {
                        XposedBridge.log(TAG + ": ctor hook fail: " + t);
                    }
                }
            });
            XposedBridge.log(TAG + ": hooked shade ctor");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook shade ctor fail: " + t);
        }
    }

    private void applyBlurToShade() {
        View v = sShadeView;
        if (v == null) { XposedBridge.log(TAG + ": shade null"); return; }
        try {
            Object vri = XposedHelpers.callMethod(v, "getViewRootImpl");
            if (vri == null) { retry("vri null"); return; }
            Object sc = XposedHelpers.callMethod(vri, "getSurfaceControl");
            if (sc == null) { retry("sc null"); return; }
            Class<?> scCls = Class.forName("android.view.SurfaceControl");
            Class<?> txCls = Class.forName("android.view.SurfaceControl$Transaction");
            Object tx = txCls.getConstructor().newInstance();
            Method m = txCls.getDeclaredMethod("setBackgroundBlurRadius", scCls, int.class);
            m.setAccessible(true);
            Object ret = m.invoke(tx, sc, FORCE_RADIUS);
            XposedBridge.log(TAG + ": setBackgroundBlurRadius(" + FORCE_RADIUS + ") -> " + ret);
            XposedHelpers.callMethod(tx, "apply");
            XposedBridge.log(TAG + ": apply ok");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": applyBlur fail: " + t);
        }
    }

    private void retry(String why) {
        if (sAttempts >= 5) { XposedBridge.log(TAG + ": give up " + why); return; }
        sAttempts++;
        if (sHandler != null) {
            sHandler.postDelayed(new Runnable() {
                public void run() { applyBlurToShade(); }
            }, 800);
        }
    }

    private void hookGlassCompat(ClassLoader cl) {
        try {
            XposedBridge.hookAllMethods(XposedHelpers.findClass(CLS_GLASS, cl),
                    "setMiGlassCompat", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    XposedBridge.log(TAG + ": setMiGlassCompat called, args=" + p.args.length
                            + (p.args.length > 1 && p.args[1] != null
                               ? " params=" + java.util.Arrays.toString((float[]) p.args[1]) : ""));
                }
            });
            XposedBridge.log(TAG + ": hooked setMiGlassCompat");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook glass fail: " + t);
        }
        try {
            XposedBridge.hookAllMethods(XposedHelpers.findClass(CLS_GLASS, cl),
                    "setMiGlassBlurRadius", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    XposedBridge.log(TAG + ": setMiGlassBlurRadius called "
                            + java.util.Arrays.toString(p.args));
                }
            });
            XposedBridge.log(TAG + ": hooked setMiGlassBlurRadius");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook glass radius fail: " + t);
        }
    }

    private void hookMaterial(ClassLoader cl) {
        try {
            XposedBridge.hookAllMethods(XposedHelpers.findClass(CLS_GLASS, cl),
                    "setMiViewMaterialTypeCompat", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    XposedBridge.log(TAG + ": setMiViewMaterialType " + p.args[0]);
                    if (p.args[0] instanceof Integer && (Integer) p.args[0] <= 0) {
                        p.args[0] = FORCE_MATERIAL;
                        XposedBridge.log(TAG + ": material 0->" + FORCE_MATERIAL);
                    }
                }
            });
            XposedBridge.log(TAG + ": hooked setMiViewMaterialTypeCompat");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook material fail: " + t);
        }
    }
}
