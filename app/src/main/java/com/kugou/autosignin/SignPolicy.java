package com.kugou.autosignin;

import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

final class SignPolicy {
    static final String[] PATHS = {
            "/youth/v1/recharge/receive_vip_listen_song",
            "/youth/v1/listen_song/upgrade_vip_reward"
    };
    static final String[] LABELS = {"每日签到", "VIP 领取"};

    static String day(long millis) {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
        return format.format(new Date(millis));
    }

    static boolean shouldRun(boolean manual, String day, String lastAttempt) {
        return manual || !day.equals(lastAttempt);
    }

    static String result(boolean httpOk, int httpCode, String body) {
        if (!httpOk) return "请求失败（HTTP " + httpCode + "）";
        try {
            JSONObject json = new JSONObject(body);
            int code = json.optInt("error_code", json.optInt("errcode", 0));
            if (code == 131001 || code == 130012) return "今日已领取";
            if (code == 20028) return "账号风控，请在 App 中查看";
            if (code == 51002 || code == 20018 || code == 20010) return "登录已失效，请重新登录";
            if (code != 0) {
                String message = json.optString("error_msg", "").trim();
                if (message.isEmpty()) message = json.optString("msg", "").trim();
                if (message.length() > 120) message = message.substring(0, 120) + "…";
                return "领取失败（错误码 " + code + "）" + (message.isEmpty() ? "" : "\n" + message);
            }
            if (json.optInt("status", -1) == 1) return "领取成功";
            return "领取失败（status=" + json.optInt("status", -1) + "）";
        } catch (Exception e) {
            return "服务端返回了无法识别的结果";
        }
    }
}
