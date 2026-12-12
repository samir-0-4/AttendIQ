package com.attendiq.config;

import jakarta.annotation.PostConstruct;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Arrays;

@Component
public class ProductionConfigValidator {

    private final Environment environment;
    private final AttendIQProperties properties;

    public ProductionConfigValidator(Environment environment, AttendIQProperties properties) {
        this.environment = environment;
        this.properties = properties;
    }

    @PostConstruct
    void validate() {
        boolean isProd = Arrays.asList(environment.getActiveProfiles()).contains("prod");
        if (!isProd) return;

        String jwtSecret = properties.getJwt().getSecret();
        if (jwtSecret == null || jwtSecret.length() < 48 || jwtSecret.contains("dev-only")) {
            throw new IllegalStateException("Production profile requires a strong JWT_SECRET (>= 48 chars)");
        }
        String bioKey = properties.getBiometric().getEncryptionKey();
        if (bioKey == null || bioKey.length() < 32 || bioKey.contains("dev-only")) {
            throw new IllegalStateException("Production profile requires a secure BIOMETRIC_ENCRYPTION_KEY (>= 32 chars)");
        }
        String aiToken = properties.getAiService().getToken();
        if (aiToken == null || aiToken.contains("dev-ai-service-token")) {
            throw new IllegalStateException("Production profile requires a secure AI_SERVICE_TOKEN");
        }
    }
}
