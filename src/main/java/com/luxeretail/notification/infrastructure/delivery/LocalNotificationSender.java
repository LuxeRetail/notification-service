package com.luxeretail.notification.infrastructure.delivery;

import com.luxeretail.notification.application.port.outbound.NotificationSender;
import com.luxeretail.notification.domain.NotificationChannel;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@Profile("local")
public class LocalNotificationSender implements NotificationSender {

    private static final Logger log =
            LoggerFactory.getLogger(LocalNotificationSender.class);

    @Override
    public String send(
            NotificationChannel channel,
            String recipient,
            String subject,
            String message
    ) {

        if (channel != NotificationChannel.EMAIL) {
            throw new IllegalArgumentException(
                    "Unsupported notification channel"
            );
        }

        String messageId = "LOCAL-" + UUID.randomUUID();

        log.info(
                "Simulated email delivery: messageId={}, subject={}",
                messageId,
                subject
        );

        return messageId;
    }
}