package com.attendiq.notification;

import com.attendiq.auth.AccountMailService;
import com.attendiq.common.BusinessException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class NotificationEmailDelivery {

    private static final Logger log = LoggerFactory.getLogger(NotificationEmailDelivery.class);

    private final AccountMailService mail;

    public NotificationEmailDelivery(AccountMailService mail) {
        this.mail = mail;
    }

    public record Request(String recipient, String title, String body) {}

    @Bean
    public ThreadPoolTaskExecutor notificationEmailExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(500);
        executor.setThreadNamePrefix("notification-email-");
        executor.setRejectedExecutionHandler((task, pool) -> log.warn("Notification email queue is full"));
        return executor;
    }

    @Async("notificationEmailExecutor")
    @TransactionalEventListener
    public void deliver(Request request) {
        if (!mail.available()) {
            return;
        }
        try {
            mail.send(request.recipient(), "[AttendIQ] " + request.title(), request.body());
        } catch (BusinessException ex) {
            log.warn("Notification email submission failed");
        }
    }
}
