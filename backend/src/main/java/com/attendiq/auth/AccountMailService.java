package com.attendiq.auth;

import com.attendiq.common.BusinessException;
import com.attendiq.config.AttendIQProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class AccountMailService {
    private static final Logger log = LoggerFactory.getLogger(AccountMailService.class);
    private static final URI RESEND_ENDPOINT = URI.create("https://api.resend.com/emails");
    private static final URI BREVO_ENDPOINT = URI.create("https://api.brevo.com/v3/smtp/email");

    private final AttendIQProperties properties;
    private final Optional<JavaMailSender> sender;
    private final ObjectMapper objectMapper;

    public AccountMailService(AttendIQProperties properties, Optional<JavaMailSender> sender, ObjectMapper objectMapper) {
        this.properties = properties;
        this.sender = sender;
        this.objectMapper = objectMapper;
    }

    public boolean available() {
        if (properties.isDemoMode() || !properties.getMail().isEnabled()) {
            return false;
        }
        if (useResend() || useBrevo()) {
            String from = properties.getMail().getFrom();
            return hasText(resolveApiKey()) && hasText(from) && !"noreply@attendiq.local".equalsIgnoreCase(from.trim());
        }
        return "smtp".equalsIgnoreCase(properties.getMail().getProvider()) && sender.isPresent();
    }

    public String applicationUrl(String path) {
        return properties.getFrontendUrl().replaceFirst("/+$", "") + path;
    }

    public void send(String recipient, String subject, String body) {
        if (!available()) {
            throw unavailable();
        }
        if (useResend()) {
            sendHttpsJson(RESEND_ENDPOINT, "Authorization", "Bearer " + resolveApiKey(),
                    Map.of("from", properties.getMail().getFrom(), "to", List.of(recipient), "subject", subject, "text", body));
            return;
        }
        if (useBrevo()) {
            sendHttpsJson(BREVO_ENDPOINT, "api-key", resolveApiKey(),
                    Map.of("sender", Map.of("name", "AttendIQ", "email", properties.getMail().getFrom()),
                            "to", List.of(Map.of("email", recipient)),
                            "subject", subject,
                            "textContent", body));
            return;
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(properties.getMail().getFrom());
        message.setTo(recipient);
        message.setSubject(subject);
        message.setText(body);
        try {
            sender.orElseThrow().send(message);
        } catch (MailException ex) {
            log.warn("SMTP email submission failed ({})", ex.getClass().getSimpleName());
            throw unavailable();
        }
    }

    private void sendHttpsJson(URI endpoint, String authHeader, String authValue, Map<String, Object> body) {
        try {
            String payload = objectMapper.writeValueAsString(body);
            HttpRequest request = HttpRequest.newBuilder(endpoint)
                    .timeout(Duration.ofSeconds(15))
                    .header(authHeader, authValue)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();
            HttpResponse<Void> response = HttpsClient.INSTANCE.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("HTTPS email delivery failed with status {}", response.statusCode());
                throw unavailable();
            }
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("HTTPS email delivery error ({})", ex.getClass().getSimpleName());
            throw unavailable();
        }
    }

    private String resolveApiKey() {
        String key = properties.getMail().getApiKey();
        if (useResend() && !hasText(key)) {
            key = properties.getMail().getResendApiKey();
        }
        return key == null ? "" : key.trim();
    }

    private boolean useResend() {
        return "resend".equalsIgnoreCase(properties.getMail().getProvider());
    }

    private boolean useBrevo() {
        return "brevo".equalsIgnoreCase(properties.getMail().getProvider());
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static BusinessException unavailable() {
        return new BusinessException("Email delivery is currently unavailable. Please try again later.", HttpStatus.SERVICE_UNAVAILABLE);
    }

    private static class HttpsClient {
        private static final HttpClient INSTANCE = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }
}
