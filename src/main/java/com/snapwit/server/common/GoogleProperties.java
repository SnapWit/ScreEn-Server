package com.snapwit.server.common;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "snapwit.google")
public record GoogleProperties(String clientId) {}
