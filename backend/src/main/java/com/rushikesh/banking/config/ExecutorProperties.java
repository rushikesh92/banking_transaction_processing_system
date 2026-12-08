package com.rushikesh.banking.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.processor")
public record ExecutorProperties(
        @DefaultValue("8") int threads,
        @DefaultValue("200") int queueCapacity,
        @DefaultValue("30") long requestTimeoutSeconds,
        @DefaultValue("30") long shutdownTimeoutSeconds) {

    public ExecutorProperties {
        if (threads < 1) {
            throw new IllegalArgumentException("app.processor.threads must be at least 1");
        }
        if (queueCapacity < 1) {
            throw new IllegalArgumentException("app.processor.queue-capacity must be at least 1");
        }
    }
}
