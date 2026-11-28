package com.kira.blurunlock;

import android.os.Handler;
import android.os.Looper;
import android.view.SurfaceControl;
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
    private static final int FORCE_RADIUS = 4;

    private static View sShadeView = null;
    private static Handler sHandler = null;
    private static int sAttempts = 0;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) {
        if (!"com.android.systemui".equals(lp.packageName)) return;
        XposedBridge.log(TAG + ": loaded in SystemUI");
        ClassLoader cl = lp.classLoader;
        hookShadeCtor(cl);
    }

    private void hookShadeCtor(ClassLoader cl) {
        try {
            Class<?> c = XposedHelpers.findClass(CLS_SHADE, cl);
            XposedBridge.hookAllConstructors(c, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    try {
                        sShadeView = (View) p.thisObject;
                        XposedBridge.log(TAG + ": captured shade view "
                                + sShadeView.getClass().getName());
                        if (sHandler == null) {
                            sHandler = new Handler(Looper.getMainLooper());
                        }
                        sAttempts = 0;
                        sHandler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                applyBlurToShade();
                            }
                        }, 1200);
                    } catch (Throwable t) {
                        XposedBridge.log(TAG + ": ctor hook body fail: " + t);
                    }
                }
            });
            XposedBridge.log(TAG + ": hooked constructors of " + CLS_SHADE);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook shade ctor fail: " + t);
        }
    }

    private void applyBlurToShade() {
        View v = sShadeView;
        if (v == null) {
            XposedBridge.log(TAG + ": applyBlur skip, shade view null");
            return;
        }
        try {
            Object vri = XposedHelpers.callMethod(v, "getViewRootImpl");
            if (vri == null) {
                retry("viewRootImpl null");
                return;
            }
            Object sc = XposedHelpers.callMethod(vri, "getSurfaceControl");
            if (sc == null) {
                retry("surfaceControl null");
                return;
            }
            Class<?> scCls = Class.forName("android.view.SurfaceControl");
            Class<?> txCls = Class.forName("android.view.SurfaceControl$Transaction");
            Object tx = txCls.getConstructor().newInstance();
            Method m = txCls.getDeclaredMethod("setBackgroundBlurRadius", scCls, int.class);
            m.setAccessible(true);
            Object ret = m.invoke(tx, sc, FORCE_RADIUS);
            XposedBridge.log(TAG + ": setBackgroundBlurRadius(" + FORCE_RADIUS
                    + ") returned " + ret);
            Object applied = XposedHelpers.callMethod(tx, "apply");
            XposedBridge.log(TAG + ": transaction.apply() -> " + applied);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": applyBlur fail: " + t);
        }
    }

    private void retry(String why) {
        if (sAttempts >= 5) {
            XposedBridge.log(TAG + ": give up, " + why);
            return;
        }
        sAttempts++;
        XposedBridge.log(TAG + ": retry " + sAttempts + " because " + why);
        if (sHandler != null) {
            sHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    applyBlurToShade();
                }
            }, 800);
        }
    }
}
