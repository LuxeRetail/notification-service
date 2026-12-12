package com.luxeretail.notification.infrastructure.delivery;

import com.luxeretail.notification.domain.NotificationChannel;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HostedMockNotificationSenderTest {

    private final HostedMockNotificationSender sender =
            new HostedMockNotificationSender();

    @Test
    void shouldSimulateEmailDelivery() {

        String messageId = sender.send(
                NotificationChannel.EMAIL,
                "customer@example.com",
                "Order Received",
                "Your order has been received."
        );

        assertNotNull(messageId);
        assertTrue(messageId.startsWith("HOSTED-MOCK-"));
    }

    @Test
    void shouldGenerateUniqueMessageIds() {

        String first = sender.send(
                NotificationChannel.EMAIL,
                "customer@example.com",
                "Order Received",
                "Test message"
        );

        String second = sender.send(
                NotificationChannel.EMAIL,
                "customer@example.com",
                "Order Received",
                "Test message"
        );

        assertNotEquals(first, second);
    }

    @Test
    void shouldRejectUnsupportedChannel() {

        assertThrows(IllegalArgumentException.class,
                () -> sender.send(
                        NotificationChannel.SMS,
                        "0770000000",
                        "Test",
                        "Test message"
                ));
    }
}