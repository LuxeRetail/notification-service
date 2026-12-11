package com.luxeretail.notification.application.port.outbound;

import com.luxeretail.notification.domain.NotificationChannel;

public interface NotificationSender {

    String send(
            NotificationChannel channel,
            String recipient,
            String subject,
            String message
    );
}