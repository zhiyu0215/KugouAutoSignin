package com.kugou.autosignin;

import org.junit.Test;
import static org.junit.Assert.*;

public class SignPolicyTest {
    @Test public void firstOpenAndManualRetry() {
        assertTrue(SignPolicy.shouldRun(false, "2026-11-15", ""));
        assertFalse(SignPolicy.shouldRun(false, "2026-11-15", "2026-11-15"));
        assertTrue(SignPolicy.shouldRun(false, "2026-11-16", "2026-11-15"));
        assertTrue(SignPolicy.shouldRun(true, "2026-11-15", "2026-11-15"));
    }

    @Test public void midnightUsesShanghai() {
        assertEquals("1970-01-01", SignPolicy.day(57599999));
        assertEquals("1970-01-02", SignPolicy.day(57600000));
    }

    @Test public void responseStatusMustBeSuccessful() {
        assertEquals("领取成功", SignPolicy.result(true, 200, "{\"status\": 1, \"error_code\": 0}"));
        assertEquals("领取失败（status=0）", SignPolicy.result(true, 200, "{\"status\":0}"));
        assertEquals("今日已领取", SignPolicy.result(true, 200, "{\"status\":0,\"error_code\":131001}"));
        assertEquals("今日已领取", SignPolicy.result(true, 200, "{\"error_code\":130012}"));
        assertTrue(SignPolicy.result(true, 200, "{\"error_code\":20028}").contains("风控"));
        assertTrue(SignPolicy.result(true, 200, "{\"error_code\":20018}").contains("登录"));
        assertTrue(SignPolicy.result(true, 200, "{\"status\":1,\"error_code\":123}").contains("错误码 123"));
        assertEquals("领取失败（错误码 297002）\n暂不满足领取条件",
                SignPolicy.result(true, 200, "{\"status\":0,\"error_code\":297002,\"error_msg\":\"暂不满足领取条件\"}"));
        assertEquals("领取失败（错误码 297002）", SignPolicy.result(true, 200, "{\"error_code\":297002}"));
        assertTrue(SignPolicy.result(false, 503, "{\"status\":1}").contains("HTTP 503"));
        assertTrue(SignPolicy.result(true, 200, "<html>").contains("无法识别"));
    }
}
