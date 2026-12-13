package com.attendiq.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration
public class RestClientConfig {

    @Bean
    public RestClient aiRestClient(AttendIQProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(3000));
        factory.setReadTimeout(Duration.ofMillis(properties.getAiService().getTimeoutMs()));

        String baseUrl = normalizeBaseUrl(properties.getAiService().getUrl());
        return RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("X-AI-Service-Token", properties.getAiService().getToken())
                .requestFactory(factory)
                .build();
    }

    private static String normalizeBaseUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return "http://localhost:8000";
        }
        String trimmed = rawUrl.trim().replaceFirst("/+$", "");
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            return trimmed;
        }
        return trimmed.contains(".onrender.com") ? "https://" + trimmed : "http://" + trimmed;
    }

    @Bean
    public RestClient llmRestClient() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(4000));
        factory.setReadTimeout(Duration.ofMillis(20000));
        return RestClient.builder()
                .requestFactory(factory)
                .build();
    }
}
