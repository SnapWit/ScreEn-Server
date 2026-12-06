package com.snapwit.server.common;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "snapwit.jwt")
public record JwtProperties(String secret, long accessTtlMinutes, long refreshTtlDays) {}
