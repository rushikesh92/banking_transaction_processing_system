package com.rushikesh.banking.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.security")
public record SecurityProperties(String jwtSecret, @DefaultValue("900") long tokenTtlSeconds) {
}
