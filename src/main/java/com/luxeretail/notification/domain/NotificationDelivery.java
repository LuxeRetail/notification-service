package com.luxeretail.notification.domain;

import java.time.Instant;

public record NotificationDelivery(

        String eventId,
        String channelRecipientKey,
        String orderId,
        String customerId,
        NotificationChannel channel,
        String templateCode,
        String locale,
        DeliveryStatus status,
        int attemptCount,
        String providerMessageId,
        String lastErrorCode,
        Instant nextAttemptAt,
        Instant sentAt

) {
}
