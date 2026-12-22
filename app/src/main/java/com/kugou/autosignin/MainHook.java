package com.kugou.autosignin;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.lang.reflect.Proxy;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public final class MainHook implements IXposedHookLoadPackage {
    private static final String TARGET = "com.kugou.android.lite";
    private static final String PROJECT = "KugouAutoSignin";
    private static final String GITHUB_URL = "https://github.com/YSJohnson/KugouAutoSignin";
    private static final String PREFS = "kugou_auto_signin";
    private static final String SETTINGS = "com.kugou.android.setting.activity.SettingFragment";
    private static final String NETWORK = "com.kugou.common.network.y";
    private static final AtomicBoolean RUNNING = new AtomicBoolean();
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    // 账号信息所在类：5.3.4 起由 com.kugou.common.environment.a 迁移到 hx.a，方法名未变。
    private static final String[] ACCOUNT_CLASSES = {
            "hx.a",
            "com.kugou.common.environment.a"
    };

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam param) {
        if (!TARGET.equals(param.packageName) || !TARGET.equals(param.processName)) return;
        XposedHelpers.findAndHookMethod(Activity.class, "onResume", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam hook) {
                Activity activity = (Activity) hook.thisObject;
                try {
                    sign(activity.getApplicationContext(), activity.getClassLoader(), false, null);
                } catch (Throwable error) {
                    log("自动签到初始化", error);
                }
            }
        });
        try {
            XposedHelpers.findAndHookMethod(SETTINGS, param.classLoader, "onCreate", Bundle.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam hook) {
                            try {
                                addProjectEntry((Activity) hook.thisObject);
                            } catch (Throwable error) {
                                log("设置入口", error);
                            }
                        }
                    });
        } catch (Throwable error) {
            log("设置页 Hook", error);
        }
    }

    private static Class<?> accountClass(ClassLoader loader) {
        for (String name : ACCOUNT_CLASSES) {
            try {
                Class<?> type = XposedHelpers.findClass(name, loader);
                if (type != null) return type;
            } catch (Throwable ignored) {
                // 换下一个候选类名
            }
        }
        throw new IllegalStateException("account class");
    }

    private static Object account(ClassLoader loader, String method) {
        return XposedHelpers.callStaticMethod(accountClass(loader), method);
    }

    // 复用宿主签名参数生成器（com.kugou.common.network.y.d），它会写入 userid/token 并计算 signature。
    @SuppressWarnings("unchecked")
    private static Map<String, String> fill(ClassLoader loader, Map<String, String> params) {
        Object result = XposedHelpers.callStaticMethod(
                XposedHelpers.findClass(NETWORK, loader), "d", params, "");
        if (result instanceof Map) return (Map<String, String>) result;
        return params;
    }

    private static long currentUser(ClassLoader loader) {
        try {
            return ((Number) account(loader, "V0")).longValue();
        } catch (Throwable error) {
            Object value = fill(loader, new LinkedHashMap<String, String>()).get("userid");
            if (value == null) return 0L;
            try {
                return Long.parseLong(value.toString());
            } catch (NumberFormatException invalid) {
                return 0L;
            }
        }
    }

    private static String currentToken(ClassLoader loader) {
        try {
            return (String) account(loader, "M0");
        } catch (Throwable error) {
            return fill(loader, new LinkedHashMap<String, String>()).get("token");
        }
    }

    private static void sign(Context context, ClassLoader loader, boolean manual, ResultCallback callback) {
        long user = currentUser(loader);
        String token = currentToken(loader);
        if (user <= 0 || token == null || token.isEmpty()) {
            if (manual) callback.onResult("请先登录酷狗概念版，再点击手动补签。");
            return;
        }
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String day = SignPolicy.day(System.currentTimeMillis());
        String attemptKey = "attempt." + user;
        if (!SignPolicy.shouldRun(manual, day, prefs.getString(attemptKey, ""))) return;
        if (!RUNNING.compareAndSet(false, true)) {
            if (manual) callback.onResult("正在执行签到，请稍候再查看结果。");
            return;
        }
        Handler main = new Handler(Looper.getMainLooper());
        EXECUTOR.execute(() -> {
            StringBuilder result = new StringBuilder(day);
            try {
                // 首次尝试即记日；失败后由弹窗中的手动补签重新执行。
                if (!prefs.edit().putString(attemptKey, day).commit()) {
                    throw new IllegalStateException("daily state");
                }
                for (int index = 0; index < SignPolicy.PATHS.length; index++) {
                    String outcome;
                    try {
                        outcome = request(loader, index, day, user, token);
                    } catch (Throwable error) {
                        log(SignPolicy.LABELS[index], error);
                        outcome = "请求失败，请检查网络和模块日志";
                    }
                    result.append('\n').append(SignPolicy.LABELS[index]).append("：").append(outcome);
                }
                prefs.edit().putString("result." + user, result.toString()).apply();
            } catch (Throwable error) {
                log("签到记录", error);
                result.append("\n签到记录保存失败，请稍后重试。");
            } finally {
                RUNNING.set(false);
            }
            String text = result.toString();
            main.post(() -> {
                if (callback != null) callback.onResult(text);
                else Toast.makeText(context, PROJECT + "\n" + text, Toast.LENGTH_LONG).show();
            });
        });
    }

    private static String request(ClassLoader loader, int index, String day, long user, String token) {
        Map<String, String> params = new LinkedHashMap<>();
        if (index == 0) {
            params.put("source_id", "90139");
            params.put("receive_day", day);
        } else {
            params.put("kugouid", Long.toString(user));
            params.put("ad_type", "1");
        }
        params = fill(loader, params);
        if (!Long.toString(user).equals(params.get("userid")) || !token.equals(params.get("token"))) {
            return "账号已变化，请使用当前账号重新补签";
        }
        // 复用宿主的 Retrofit/OkHttp，保留签名、设备参数与原生请求头。
        Object builder = XposedHelpers.newInstance(XposedHelpers.findClass("retrofit2.w$b", loader));
        XposedHelpers.callMethod(builder, "n", "KugouAutoSignin");
        XposedHelpers.callMethod(builder, "o", (Object) new String[]{"https://gateway.kugou.com" + SignPolicy.PATHS[index]});
        XposedHelpers.callMethod(builder, "m");
        Object retrofit = XposedHelpers.callMethod(builder, "e");
        Class<?> serviceClass = XposedHelpers.findClass(
                "com.kugou.android.app.home.channel.protocol.IChannelCommonService", loader);
        Object service = XposedHelpers.callMethod(retrofit, "c", serviceClass);
        Class<?> bodyClass = XposedHelpers.findClass("okhttp3.RequestBody", loader);
        Object body = XposedHelpers.callStaticMethod(bodyClass, "create", new Class<?>[]{
                XposedHelpers.findClass("okhttp3.MediaType", loader), String.class}, null, "");
        Object call = XposedHelpers.callMethod(service, "post3", params, body);
        Object response = XposedHelpers.callMethod(call, "execute");
        boolean ok = (Boolean) XposedHelpers.callMethod(response, "f");
        int code = (Integer) XposedHelpers.callMethod(response, "b");
        Object responseBody = XposedHelpers.callMethod(response, ok ? "a" : "d");
        if (responseBody == null) return "响应为空（HTTP " + code + "）";
        try {
            return SignPolicy.result(ok, code, (String) XposedHelpers.callMethod(responseBody, "string"));
        } finally {
            XposedHelpers.callMethod(responseBody, "close");
        }
    }

    private static void addProjectEntry(Activity activity) {
        if (XposedHelpers.getAdditionalInstanceField(activity, "kugouAutoSigninEntry") != null) return;
        ClassLoader loader = activity.getClassLoader();
        Class<?> preferenceClass = XposedHelpers.findClass("com.kugou.framework.setting.preference.Preference", loader);
        Object preference = XposedHelpers.newInstance(preferenceClass, activity);
        XposedHelpers.callMethod(preference, "r0", PROJECT);
        XposedHelpers.callMethod(preference, "p0", "自动签到与领取记录");
        XposedHelpers.callMethod(preference, "m0", -100);
        Class<?> listener = XposedHelpers.findClass(
                "com.kugou.framework.setting.preference.Preference$OnPreferenceClickListener", loader);
        Object callback = Proxy.newProxyInstance(loader, new Class<?>[]{listener}, (proxy, method, args) -> {
            switch (method.getName()) {
                case "onPreferenceClick": showProjectDialog(activity); return true;
                case "hashCode": return System.identityHashCode(proxy);
                case "equals": return proxy == args[0];
                case "toString": return PROJECT;
                default: return null;
            }
        });
        XposedHelpers.callMethod(preference, "l0", callback);
        Object screen = XposedHelpers.callMethod(activity, "getPreferenceScreen");
        if (!Boolean.TRUE.equals(XposedHelpers.callMethod(screen, "z0", preference))) {
            throw new IllegalStateException("add preference");
        }
        XposedHelpers.setAdditionalInstanceField(activity, "kugouAutoSigninEntry", preference);
    }

    private static void showProjectDialog(Activity activity) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        ClassLoader loader = activity.getClassLoader();
        long user = 0L;
        String token = null;
        try {
            user = currentUser(loader);
            token = currentToken(loader);
        } catch (Throwable error) {
            log("读取账号", error);
        }
        SharedPreferences prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String last = prefs.getString("result." + user, "尚无签到记录");
        if (user <= 0 || token == null || token.isEmpty()) {
            last = "请先登录酷狗概念版，再点击手动补签。";
        }
        ProjectDialog dialog = new ProjectDialog(activity, last);
        dialog.setGithubAction(() -> {
            try {
                activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB_URL)));
            } catch (ActivityNotFoundException error) {
                Toast.makeText(activity, "请安装可打开网页的浏览器", Toast.LENGTH_SHORT).show();
            }
        });
        dialog.setSignAction(() -> {
            dialog.setResult("正在尝试两个签到接口，请稍候……", true);
            try {
                sign(activity.getApplicationContext(), loader, true, text -> {
                    if (activity.isFinishing() || activity.isDestroyed() || !dialog.isShowing()) return;
                    dialog.setResult(text, false);
                });
            } catch (Throwable error) {
                log("手动补签", error);
                dialog.setResult("启动签到失败，请查看模块日志。", false);
            }
        });
        dialog.show();
    }

    private static void log(String step, Throwable error) {
        // 异常消息可能含完整请求地址，只记录类型以免泄露凭据。
        XposedBridge.log(PROJECT + " " + step + ": " + error.getClass().getSimpleName());
    }

    private interface ResultCallback { void onResult(String text); }
}
