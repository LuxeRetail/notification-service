package com.luxeretail.notification.application.dto;

public record OrderEvent(
        String eventId,
        String eventType,
        String orderId,
        String orderNumber,
        String customerId,
        String currency,
        Long totalMinor,
        String status,
        String reason
) {
}