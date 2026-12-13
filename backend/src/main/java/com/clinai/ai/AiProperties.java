package com.clinai.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.ai")
public record AiProperties(String baseUrl, String apiKey, String model, Integer timeoutSeconds) {
    public boolean enabled() {
        return baseUrl != null && !baseUrl.isBlank()
                && apiKey != null && !apiKey.isBlank()
                && model != null && !model.isBlank();
    }
    public int timeout() { return timeoutSeconds == null ? 30 : Math.max(5, Math.min(timeoutSeconds, 120)); }
}
