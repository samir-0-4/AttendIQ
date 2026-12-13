package com.attendiq.auth;

import com.attendiq.common.BusinessException;
import com.attendiq.config.AttendIQProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class AccountMailService {
    private static final Logger log = LoggerFactory.getLogger(AccountMailService.class);

    private final AttendIQProperties properties;
    private final Optional<JavaMailSender> sender;

    public AccountMailService(AttendIQProperties properties, Optional<JavaMailSender> sender) {
        this.properties = properties;
        this.sender = sender;
    }

    public boolean available() {
        return !properties.isDemoMode() && properties.getMail().isEnabled() && sender.isPresent();
    }

    public String applicationUrl(String path) {
        return properties.getFrontendUrl().replaceFirst("/+$", "") + path;
    }

    public void send(String recipient, String subject, String body) {
        if (!available()) {
            throw unavailable();
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(properties.getMail().getFrom());
        message.setTo(recipient);
        message.setSubject(subject);
        message.setText(body);
        try {
            sender.orElseThrow().send(message);
        } catch (MailException ex) {
            log.warn("Account email submission failed ({})", ex.getClass().getSimpleName());
            throw unavailable();
        }
    }

    private static BusinessException unavailable() {
        return new BusinessException("Email delivery is currently unavailable. Please try again later.", HttpStatus.SERVICE_UNAVAILABLE);
    }
}
