package com.snapwit.server.admin;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** apiKey가 비어 있으면 관리자 API는 모두 막힌다(403). */
@ConfigurationProperties(prefix = "snapwit.admin")
public record AdminProperties(String apiKey, boolean linkCheckEnabled) {}
