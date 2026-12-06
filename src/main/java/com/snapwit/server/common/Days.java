package com.snapwit.server.common;

import java.time.LocalDate;
import java.time.ZoneId;

/** "하루" 기준은 한국 시간. (일일 퀴즈·집계 모두 이 기준) */
public final class Days {
    public static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    private Days() {}
    public static LocalDate today() { return LocalDate.now(ZONE); }
}
