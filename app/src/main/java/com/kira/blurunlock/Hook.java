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
    private static final int DEFAULT_RADIUS = 10;
    private static final int FORCE_SELF_BLUR = 40;
    private static View sShadeView = null;
    private static Handler sHandler = null;
    private static int sApplied = 0;
    private static int sZeroHits = 0;
    private static int sNonZero = 0;
    private static int sRegionHits = 0;
    private static int sGlassHits = 0;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) {
        if (!"com.android.systemui".equals(lp.packageName)) return;
        XposedBridge.log(TAG + ": loaded in SystemUI v11");
        ClassLoader cl = lp.classLoader;
        hookTransaction(cl);
        hookShadeCtor(cl);
        hookShadeRadiusMethod(cl);
        hookSelfBlur(cl);
        hookMiBlurCompat(cl);
        hookMiGlass(cl);
    }

    private static String shortStack() {
        try {
            StackTraceElement[] st = new Throwable().getStackTrace();
            StringBuilder sb = new StringBuilder();
            int n = 0;
            for (int i = 2; i < st.length && n < 4; i++) {
                String cn = st[i].getClassName();
                if (cn.startsWith("de.robv") || cn.startsWith("java.lang.reflect")) continue;
                sb.append(cn).append('.').append(st[i].getMethodName()).append(" | ");
                n++;
            }
            return sb.toString();
        } catch (Throwable t) { return "?"; }
    }

    private static Method sGetInt = null;

    private static int radius() {
        try {
            if (sGetInt == null) {
                Class<?> sp = Class.forName("android.os.SystemProperties");
                sGetInt = sp.getMethod("getInt", String.class, int.class);
            }
            Object v = sGetInt.invoke(null, "persist.sys.kira.blur", DEFAULT_RADIUS);
            int r = (Integer) v;
            if (r < 0) r = 0;
            if (r > 200) r = 200;
            return r;
        } catch (Throwable t) {
            return DEFAULT_RADIUS;
        }
    }

    private void hookTransaction(ClassLoader cl) {
        try {
            Class<?> txCls = XposedHelpers.findClass("android.view.SurfaceControl$Transaction", cl);
            XposedBridge.hookAllMethods(txCls, "setBackgroundBlurRadius", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    if (p.args != null && p.args.length == 2 && p.args[1] instanceof Integer) {
                        int old = (Integer) p.args[1];
                        if (old == 0) {
                            p.args[1] = radius();
                            if (sZeroHits++ < 3) {
                                XposedBridge.log(TAG + ": TX.setBackgroundBlurRadius 0->" + radius()
                                        + " caller=" + shortStack());
                            }
                        } else if (sNonZero++ < 5) {
                            XposedBridge.log(TAG + ": TX.setBackgroundBlurRadius " + old + " (kept) sc=" + p.args[0]);
                        }
                    }
                }
            });
            XposedBridge.log(TAG + ": hooked Transaction.setBackgroundBlurRadius");
            try {
                XposedBridge.hookAllMethods(txCls, "setBlurRegions", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        if (sRegionHits++ < 3) {
                            XposedBridge.log(TAG + ": TX.setBlurRegions args=" + (p.args == null ? 0 : p.args.length));
                        }
                    }
                });
                XposedBridge.log(TAG + ": hooked Transaction.setBlurRegions");
            } catch (Throwable t) {
                XposedBridge.log(TAG + ": no setBlurRegions: " + t);
            }
            try {
                XposedBridge.hookAllMethods(txCls, "setBlurEnabled", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        XposedBridge.log(TAG + ": TX.setBlurEnabled " + Arrays.toString(p.args));
                    }
                });
                XposedBridge.log(TAG + ": hooked Transaction.setBlurEnabled");
            } catch (Throwable t) {
                XposedBridge.log(TAG + ": no setBlurEnabled: " + t);
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hookTransaction fail: " + t);
        }
    }

    private final Runnable sTick = new Runnable() {
        public void run() {
            applyBlurToShade("tick");
            if (sHandler != null) sHandler.postDelayed(this, 2000);
        }
    };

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
                        sHandler.postDelayed(sTick, 800);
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
                        XposedBridge.log(TAG + ": shade.setBackgroundBlurRadius arg=" + p.args[0]);
                    }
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
                    XposedBridge.log(TAG + ": View.setBackgroundBlurRadius arg=" + (p.args == null ? "null" : Arrays.toString(p.args))
                            + " cls=" + p.thisObject.getClass().getName());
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
            if (vri == null) return;
            Object sc = XposedHelpers.callMethod(vri, "getSurfaceControl");
            if (sc == null) return;
            Class<?> scCls = Class.forName("android.view.SurfaceControl");
            Class<?> txCls = Class.forName("android.view.SurfaceControl$Transaction");
            Object tx = txCls.getConstructor().newInstance();
            Method m = txCls.getDeclaredMethod("setBackgroundBlurRadius", scCls, int.class);
            m.setAccessible(true);
            m.invoke(tx, sc, radius());
            XposedHelpers.callMethod(tx, "apply");
            sApplied++;
            if (sApplied <= 4) {
                XposedBridge.log(TAG + ": apply#" + sApplied + " (" + why + ") sc=" + sc);
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": applyBlur fail: " + t);
        }
    }

    private void hookRenderNode(View v) {
        try {
            Object rn = XposedHelpers.callMethod(v, "getRenderNode");
            if (rn == null) return;
            Class<?> rnCls = rn.getClass();
            XposedBridge.log(TAG + ": renderNode class = " + rnCls.getName());
            try {
                XposedBridge.hookAllMethods(rnCls, "setSelfBlur", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        XposedBridge.log(TAG + ": RN.setSelfBlur " + Arrays.toString(p.args));
                    }
                });
                XposedBridge.log(TAG + ": hooked RN.setSelfBlur");
            } catch (Throwable t) {
                XposedBridge.log(TAG + ": RN.setSelfBlur miss: " + t);
            }
            try {
                XposedBridge.hookAllMethods(rnCls, "setSelfBlurRadius", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        XposedBridge.log(TAG + ": RN.setSelfBlurRadius " + Arrays.toString(p.args));
                    }
                });
                XposedBridge.log(TAG + ": hooked RN.setSelfBlurRadius");
            } catch (Throwable t) {
                XposedBridge.log(TAG + ": RN.setSelfBlurRadius miss: " + t);
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hookRenderNode fail: " + t);
        }
    }

    private void hookSelfBlur(ClassLoader cl) {
        try {
            Class<?> v = XposedHelpers.findClass("android.view.View", cl);
            try {
                XposedBridge.hookAllMethods(v, "setSelfBlur", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        XposedBridge.log(TAG + ": View.setSelfBlur " + Arrays.toString(p.args)
                                + " cls=" + p.thisObject.getClass().getName());
                    }
                });
                XposedBridge.log(TAG + ": hooked View.setSelfBlur");
            } catch (Throwable t) {
                XposedBridge.log(TAG + ": View.setSelfBlur miss: " + t);
            }
            try {
                XposedBridge.hookAllMethods(v, "setSelfBlurRadius", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        XposedBridge.log(TAG + ": View.setSelfBlurRadius " + Arrays.toString(p.args)
                                + " cls=" + p.thisObject.getClass().getName());
                    }
                });
                XposedBridge.log(TAG + ": hooked View.setSelfBlurRadius");
            } catch (Throwable t) {
                XposedBridge.log(TAG + ": View.setSelfBlurRadius miss: " + t);
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hookSelfBlur fail: " + t);
        }
    }

    private void hookMiGlass(ClassLoader cl) {
        try {
            Class<?> c = Class.forName("com.miui.systemui.util.MiGlassCompat", false, cl);
            XposedBridge.log(TAG + ": MiGlassCompat found");
            try {
                XposedBridge.hookAllMethods(c, "isMiGlassEffectEnable", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam p) {
                        if (sGlassHits++ < 5) {
                            XposedBridge.log(TAG + ": isMiGlassEffectEnable -> " + p.getResult());
                        }
                        p.setResult(Boolean.TRUE);
                    }
                });
                XposedBridge.log(TAG + ": hooked isMiGlassEffectEnable (forced true)");
            } catch (Throwable t) {
                XposedBridge.log(TAG + ": isMiGlassEffectEnable miss: " + t);
            }
            try {
                XposedBridge.hookAllMethods(c, "setMiGlassEffectEnable", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        XposedBridge.log(TAG + ": setMiGlassEffectEnable " + Arrays.toString(p.args));
                    }
                });
                XposedBridge.log(TAG + ": hooked setMiGlassEffectEnable");
            } catch (Throwable t) {
                XposedBridge.log(TAG + ": setMiGlassEffectEnable miss: " + t);
            }
            String[] names = {"setMiGlassCompat", "setMiGlassBlurRadius", "setMiGlassSdfMaxSizeCompat", "setMiGlassClip", "setMiViewMaterialTypeCompat"};
            for (final String n : names) {
                try {
                    XposedBridge.hookAllMethods(c, n, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam p) {
                            StringBuilder sb = new StringBuilder();
                            if (p.args != null) {
                                for (int i = 0; i < p.args.length && i < 6; i++) {
                                    Object o = p.args[i];
                                    if (o instanceof float[]) {
                                        sb.append("[floats:").append(((float[]) o).length).append("] ");
                                    } else {
                                        sb.append(String.valueOf(o)).append(' ');
                                    }
                                }
                            }
                            String who = (p.thisObject == null) ? "static" : p.thisObject.getClass().getName();
                            XposedBridge.log(TAG + ": MG." + n + " this=" + who + " args=" + sb);
                        }
                    });
                    XposedBridge.log(TAG + ": hooked " + n);
                } catch (Throwable t) {
                    XposedBridge.log(TAG + ": " + n + " miss: " + t);
                }
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": MiGlassCompat not found: " + t);
        }
    }

    private void hookMiBlurCompat(ClassLoader cl) {
        String[] names = {"com.miui.systemui.util.MiBlurCompat"};
        for (String n : names) {
            try {
                Class<?> c = Class.forName(n, false, cl);
                XposedBridge.hookAllMethods(c, "setMiBackgroundBlurRadiusCompat", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam p) {
                        XposedBridge.log(TAG + ": MiBlurCompat.radius " + (p.args == null ? "null" : Arrays.toString(p.args)));
                    }
                });
                XposedBridge.log(TAG + ": hooked " + n);
            } catch (Throwable t) {
                XposedBridge.log(TAG + ": hook " + n + " fail: " + t);
            }
        }
    }
}
