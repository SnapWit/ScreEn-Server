package com.snapwit.server.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** model은 무료로 쓸 수 있는 이름이 자주 바뀌니 AI Studio에서 확인해 환경변수로 바꾼다. */
@ConfigurationProperties(prefix = "snapwit.ai")
public record AiProperties(String geminiApiKey, String geminiModel, boolean autoGenerateEnabled, int autoGeneratePerRun) {}
