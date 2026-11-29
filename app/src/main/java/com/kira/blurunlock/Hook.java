package com.kira.blurunlock;

import android.os.Handler;
import android.os.Looper;
import android.view.View;
import java.lang.reflect.Method;
import java.util.Arrays;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class Hook implements IXposedHookLoadPackage {
    private static final String TAG = "BlurUnlock";
    private static final String CLS_SHADE = "com.android.systemui.shade.NotificationShadeWindowView";
    private static final int FORCE_RADIUS = 40;
    private static final int FORCE_SELF_BLUR = 40;
    private static View sShadeView = null;
    private static Handler sHandler = null;
    private static int sApplied = 0;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) {
        if (!"com.android.systemui".equals(lp.packageName)) return;
        XposedBridge.log(TAG + ": loaded in SystemUI v10");
        ClassLoader cl = lp.classLoader;
        hookShadeCtor(cl);
        hookShadeRadiusMethod(cl);
        hookSelfBlur(cl);
        hookMiBlurCompat(cl);
    }

    private void hookShadeCtor(ClassLoader cl) {
        try {
            Class<?> c = XposedHelpers.findClass(CLS_SHADE, cl);
            XposedBridge.hookAllConstructors(c, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    try {
                        sShadeView = (View) p.thisObject;
                        XposedBridge.log(TAG + ": captured shade view hash=" + sShadeView.hashCode());
                        if (sHandler == null) sHandler = new Handler(Looper.getMainLooper());
                        sApplied = 0;
                        for (int i = 1; i <= 20; i++) {
                            sHandler.postDelayed(new Runnable() {
                                public void run() { applyBlurToShade("tick"); }
                            }, 1000L * i);
                        }
                        hookRenderNode(sShadeView);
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

    private void hookShadeRadiusMethod(ClassLoader cl) {
        try {
            Class<?> c = XposedHelpers.findClass(CLS_SHADE, cl);
            XposedBridge.hookAllMethods(c, "setBackgroundBlurRadius", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    if (p.args != null && p.args.length == 1 && p.args[0] instanceof Integer) {
                        int old = (Integer) p.args[0];
                        p.args[0] = FORCE_RADIUS;
                        XposedBridge.log(TAG + ": shade.setBackgroundBlurRadius " + old + " -> " + FORCE_RADIUS);
                    }
                }
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    if (sShadeView != null) applyBlurToShade("after-set");
                }
            });
            XposedBridge.log(TAG + ": hooked shade.setBackgroundBlurRadius");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook shade.setBackgroundBlurRadius fail: " + t);
        }
        try {
            Class<?> v = XposedHelpers.findClass("android.view.View", cl);
            XposedBridge.hookAllMethods(v, "setBackgroundBlurRadius", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    if (p.args != null && p.args.length == 1 && p.args[0] instanceof Integer) {
                        int old = (Integer) p.args[0];
                        p.args[0] = FORCE_RADIUS;
                        XposedBridge.log(TAG + ": View.setBackgroundBlurRadius " + old + " -> " + FORCE_RADIUS
                                + " cls=" + p.thisObject.getClass().getName());
                    }
                }
            });
            XposedBridge.log(TAG + ": hooked View.setBackgroundBlurRadius");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook View.setBackgroundBlurRadius fail: " + t);
        }
    }

    private void applyBlurToShade(String why) {
        View v = sShadeView;
        if (v == null) return;
        try {
            Object vri = XposedHelpers.callMethod(v, "getViewRootImpl");
            if (vri == null) { XposedBridge.log(TAG + ": vri null (" + why + ")"); return; }
            Object sc = XposedHelpers.callMethod(vri, "getSurfaceControl");
            if (sc == null) { XposedBridge.log(TAG + ": sc null (" + why + ")"); return; }
            Class<?> scCls = Class.forName("android.view.SurfaceControl");
            Class<?> txCls = Class.forName("android.view.SurfaceControl$Transaction");
            Object tx = txCls.getConstructor().newInstance();
            try {
                Method be = txCls.getDeclaredMethod("setBlurEnabled", scCls, boolean.class);
                be.setAccessible(true);
                be.invoke(tx, sc, Boolean.TRUE);
            } catch (Throwable ignored) { }
            Method m = txCls.getDeclaredMethod("setBackgroundBlurRadius", scCls, int.class);
            m.setAccessible(true);
            m.invoke(tx, sc, FORCE_RADIUS);
            XposedHelpers.callMethod(tx, "apply");
            sApplied++;
            if (sApplied <= 6 || sApplied % 10 == 0) {
                XposedBridge.log(TAG + ": apply#" + sApplied + " (" + why + ") radius=" + FORCE_RADIUS + " sc=" + sc);
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": applyBlur fail (" + why + "): " + t);
        }
    }

    private void hookRenderNode(View v) {
        try {
            Object rn = XposedHelpers.callMethod(v, "getRenderNode");
            if (rn == null) { XposedBridge.log(TAG + ": renderNode null"); return; }
            Class<?> rnCls = rn.getClass();
            XposedBridge.log(TAG + ": renderNode class = " + rnCls.getName());
            XposedBridge.hookAllMethods(rnCls, "setSelfBlur", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    XposedBridge.log(TAG + ": RenderNode.setSelfBlur " + Arrays.toString(p.args));
                    if (p.args != null && p.args.length >= 1 && p.args[0] instanceof Integer) {
                        int old = (Integer) p.args[0];
                        if (old < FORCE_SELF_BLUR) p.args[0] = FORCE_SELF_BLUR;
                    }
                }
            });
            XposedBridge.log(TAG + ": hooked RenderNode.setSelfBlur via instance class");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hookRenderNode fail: " + t);
        }
    }

    private void hookSelfBlur(ClassLoader cl) {
        try {
            Class<?> v = XposedHelpers.findClass("android.view.View", cl);
            XposedBridge.hookAllMethods(v, "setSelfBlur", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    XposedBridge.log(TAG + ": View.setSelfBlur " + Arrays.toString(p.args)
                            + " cls=" + p.thisObject.getClass().getName());
                    if (p.args != null && p.args.length >= 1 && p.args[0] instanceof Integer) {
                        int old = (Integer) p.args[0];
                        if (old < FORCE_SELF_BLUR) p.args[0] = FORCE_SELF_BLUR;
                    }
                }
            });
            XposedBridge.log(TAG + ": hooked View.setSelfBlur");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook View.setSelfBlur fail: " + t);
        }
    }

    private void hookMiBlurCompat(ClassLoader cl) {
        String[] names = {"com.miui.systemui.util.MiBlurCompat", "android.util.Chot"};
        for (String n : names) {
            try {
                Class<?> c = Class.forName(n, false, cl);
                XposedBridge.hookAllMethods(c, "setMiBackgroundBlurRadiusCompat", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        XposedBridge.log(TAG + ": MiBlurCompat.setMiBackgroundBlurRadiusCompat " + Arrays.toString(p.args));
                        if (p.args != null) {
                            for (int i = p.args.length - 1; i >= 0; i--) {
                                if (p.args[i] instanceof Integer) {
                                    p.args[i] = FORCE_RADIUS;
                                    break;
                                }
                            }
                        }
                    }
                });
                XposedBridge.log(TAG + ": hooked " + n + ".setMiBackgroundBlurRadiusCompat");
            } catch (Throwable t) {
                XposedBridge.log(TAG + ": hook " + n + " fail: " + t);
            }
        }
    }
}
