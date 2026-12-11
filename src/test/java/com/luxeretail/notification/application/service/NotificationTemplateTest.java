package com.luxeretail.notification.application.service;

import com.luxeretail.notification.application.dto.OrderEvent;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NotificationTemplateTest {

    private OrderEvent createEvent(String eventType) {

        return new OrderEvent(
                "event-001",
                eventType,
                "order-001",
                "LR-2026-001000",
                "customer-001",
                "USD",
                2000L,
                "RESERVED",
                null
        );
    }

    @Test
    void shouldGenerateOrderCreatedTemplate() {

        var template = NotificationTemplate.from(
                createEvent("OrderCreated")
        );

        assertEquals("ORDER_CREATED", template.code());
        assertEquals("Order Received", template.subject());
        assertFalse(template.message().isBlank());
    }

    @Test
    void shouldGenerateOrderReservedTemplate() {

        var template = NotificationTemplate.from(
                createEvent("OrderReserved")
        );

        assertEquals("ORDER_RESERVED", template.code());
        assertEquals("Stock Reserved", template.subject());
    }

    @Test
    void shouldGenerateReservationFailedTemplate() {

        var template = NotificationTemplate.from(
                createEvent("OrderReservationFailed")
        );

        assertEquals("ORDER_FAILED", template.code());
    }

    @Test
    void shouldGenerateOrderCancelledTemplate() {

        var template = NotificationTemplate.from(
                createEvent("OrderCancelled")
        );

        assertEquals("ORDER_CANCELLED", template.code());
    }
}