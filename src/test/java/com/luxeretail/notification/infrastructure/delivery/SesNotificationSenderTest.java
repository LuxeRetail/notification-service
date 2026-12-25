package com.luxeretail.notification.infrastructure.delivery;

import com.luxeretail.notification.domain.NotificationChannel;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.sesv2.SesV2Client;
import software.amazon.awssdk.services.sesv2.model.SendEmailRequest;
import software.amazon.awssdk.services.sesv2.model.SendEmailResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SesNotificationSenderTest {

    @Test
    void sendsEmailThroughSesAndReturnsTheProviderMessageId() {
        var sesClient = mock(SesV2Client.class);
        when(sesClient.sendEmail(any(SendEmailRequest.class)))
                .thenReturn(SendEmailResponse.builder().messageId("0108-test-message").build());
        var sender = new SesNotificationSender(sesClient, "sender@example.com");

        String messageId = sender.send(NotificationChannel.EMAIL, "buyer@example.com",
                "Order LR-2026-001007 received", "Thank you for your order");

        assertEquals("0108-test-message", messageId);
        ArgumentCaptor<SendEmailRequest> captor = ArgumentCaptor.forClass(SendEmailRequest.class);
        verify(sesClient).sendEmail(captor.capture());
        SendEmailRequest request = captor.getValue();
        assertEquals("sender@example.com", request.fromEmailAddress());
        assertTrue(request.destination().toAddresses().contains("buyer@example.com"));
        assertEquals("Order LR-2026-001007 received", request.content().simple().subject().data());
        assertEquals("Thank you for your order", request.content().simple().body().text().data());
    }

    @Test
    void rejectsUnsupportedChannelsBeforeCallingSes() {
        var sesClient = mock(SesV2Client.class);
        var sender = new SesNotificationSender(sesClient, "sender@example.com");

        assertThrows(IllegalArgumentException.class,
                () -> sender.send(NotificationChannel.SMS, "buyer@example.com", "Subject", "Message"));
    }
}
