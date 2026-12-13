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

    private final AttendIQProperties properties;
    private final Optional<JavaMailSender> sender;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public AccountMailService(AttendIQProperties properties, Optional<JavaMailSender> sender, ObjectMapper objectMapper) {
        this.properties = properties;
        this.sender = sender;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    public boolean available() {
        if (properties.isDemoMode() || !properties.getMail().isEnabled()) {
            return false;
        }
        return useResend() ? hasText(properties.getMail().getResendApiKey()) : sender.isPresent();
    }

    public String applicationUrl(String path) {
        return properties.getFrontendUrl().replaceFirst("/+$", "") + path;
    }

    public void send(String recipient, String subject, String body) {
        if (!available()) {
            throw unavailable();
        }
        if (useResend()) {
            sendViaResend(recipient, subject, body);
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

    private void sendViaResend(String recipient, String subject, String body) {
        try {
            String payload = objectMapper.writeValueAsString(Map.of(
                    "from", properties.getMail().getFrom(),
                    "to", List.of(recipient),
                    "subject", subject,
                    "text", body
            ));
            HttpRequest request = HttpRequest.newBuilder(RESEND_ENDPOINT)
                    .timeout(Duration.ofSeconds(15))
                    .header("Authorization", "Bearer " + properties.getMail().getResendApiKey().trim())
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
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

    private boolean useResend() {
        return "resend".equalsIgnoreCase(properties.getMail().getProvider());
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static BusinessException unavailable() {
        return new BusinessException("Email delivery is currently unavailable. Please try again later.", HttpStatus.SERVICE_UNAVAILABLE);
    }
}
