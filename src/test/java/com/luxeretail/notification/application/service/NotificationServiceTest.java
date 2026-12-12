package com.luxeretail.notification.application.service;

import com.luxeretail.notification.application.dto.OrderEvent;
import com.luxeretail.notification.application.port.outbound.CustomerContactPort;
import com.luxeretail.notification.application.port.outbound.NotificationRepository;
import com.luxeretail.notification.application.port.outbound.NotificationSender;
import com.luxeretail.notification.domain.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class NotificationServiceTest {

        private NotificationRepository repository;
        private NotificationSender sender;
        private CustomerContactPort customerContactPort;
        private NotificationService service;

        private final String eventId = "event-001";
        private final String recipientKey = "EMAIL";

        @BeforeEach
        void setUp() {

                repository = mock(NotificationRepository.class);
                sender = mock(NotificationSender.class);
                customerContactPort = mock(CustomerContactPort.class);

                service = new NotificationService(
                                repository,
                                sender,
                                customerContactPort);
        }

        private OrderEvent createEvent() {

                return new OrderEvent(
                                eventId,
                                "OrderCreated",
                                "order-001",
                                "LR-2026-001000",
                                "customer-001",
                                "USD",
                                2000L,
                                null,
                                null);
        }

        private NotificationDelivery createDelivery(
                        DeliveryStatus status,
                        int attempts) {

                return new NotificationDelivery(
                                eventId,
                                recipientKey,
                                "order-001",
                                "customer-001",
                                NotificationChannel.EMAIL,
                                "ORDER_CREATED",
                                "en",
                                status,
                                attempts,
                                status == DeliveryStatus.SENT
                                                ? "LOCAL-001"
                                                : null,
                                null,
                                null,
                                status == DeliveryStatus.SENT
                                                ? Instant.now()
                                                : null);
        }

        @Test
        void shouldSendNotificationSuccessfully() {

                when(repository.createIfAbsent(any()))
                                .thenReturn(true);

                when(repository.findById(eventId, recipientKey))
                                .thenReturn(Optional.of(
                                                createDelivery(DeliveryStatus.PENDING, 0)));

                when(repository.updateIfUnchanged(any(), any()))
                                .thenReturn(true);

                when(customerContactPort.findByCustomerId("customer-001"))
                                .thenReturn(Optional.of(
                                                new CustomerContactPort.CustomerContact(
                                                                "customer-001",
                                                                "test@example.com",
                                                                "en")));

                when(sender.send(
                                eq(NotificationChannel.EMAIL),
                                eq("test@example.com"),
                                anyString(),
                                anyString())).thenReturn("LOCAL-001");

                service.process(createEvent());

                ArgumentCaptor<NotificationDelivery> captor = ArgumentCaptor.forClass(NotificationDelivery.class);

                verify(repository, times(2))
                                .updateIfUnchanged(any(), captor.capture());

                NotificationDelivery result = captor.getValue();

                assertEquals(DeliveryStatus.SENT, result.status());
                assertEquals(1, result.attemptCount());
                assertEquals("LOCAL-001", result.providerMessageId());
                assertNotNull(result.sentAt());

                verify(sender, times(1)).send(
                                any(), anyString(), anyString(), anyString());
        }

        @Test
        void shouldIgnoreAlreadySentEvent() {

                when(repository.createIfAbsent(any()))
                                .thenReturn(false);

                when(repository.findById(eventId, recipientKey))
                                .thenReturn(Optional.of(
                                                createDelivery(DeliveryStatus.SENT, 1)));

                service.process(createEvent());

                verifyNoInteractions(sender);
                verifyNoInteractions(customerContactPort);

                verify(repository, never())
                                .updateIfUnchanged(any(), any());
        }

        @Test
        void shouldMarkDeliveryFailedWhenCustomerNotFound() {

                when(repository.createIfAbsent(any()))
                                .thenReturn(true);

                when(repository.findById(eventId, recipientKey))
                                .thenReturn(Optional.of(
                                                createDelivery(DeliveryStatus.PENDING, 0)));

                when(repository.updateIfUnchanged(any(), any()))
                                .thenReturn(true);

                when(customerContactPort.findByCustomerId("customer-001"))
                                .thenReturn(Optional.empty());

                assertThrows(
                                RuntimeException.class,
                                () -> service.process(createEvent()));

                ArgumentCaptor<NotificationDelivery> captor = ArgumentCaptor.forClass(NotificationDelivery.class);

                verify(repository, times(2))
                                .updateIfUnchanged(any(), captor.capture());

                NotificationDelivery result = captor.getValue();

                assertEquals(DeliveryStatus.FAILED, result.status());
                assertEquals(1, result.attemptCount());
                assertEquals("DELIVERY_FAILED", result.lastErrorCode());
                assertNotNull(result.nextAttemptAt());

                verifyNoInteractions(sender);
        }

        @Test
        void shouldStopAfterMaximumAttempts() {

                when(repository.createIfAbsent(any()))
                                .thenReturn(false);

                when(repository.findById(eventId, recipientKey))
                                .thenReturn(Optional.of(
                                                createDelivery(DeliveryStatus.FAILED, 3)));

                assertThrows(
                                RuntimeException.class,
                                () -> service.process(createEvent()));

                verifyNoInteractions(sender);
                verifyNoInteractions(customerContactPort);
        }

        @Test
        void eventIdCannotBeReusedForDifferentCustomer() {
                when(repository.findById(eventId, recipientKey))
                                .thenReturn(Optional.of(createDelivery(DeliveryStatus.SENT, 1)));
                var conflicting = new OrderEvent(eventId, "OrderCreated", "order-001", "LR-2026-001000",
                                "different-customer", "USD", 2000L, null, null);
                assertThrows(IllegalArgumentException.class, () -> service.process(conflicting));
                verifyNoInteractions(sender, customerContactPort);
        }

        @Test
        void shouldRecoverExpiredProcessingLease() {

                var expiredDelivery = new NotificationDelivery(
                                eventId,
                                recipientKey,
                                "order-001",
                                "customer-001",
                                NotificationChannel.EMAIL,
                                "ORDER_CREATED",
                                "en",
                                DeliveryStatus.PROCESSING,
                                1,
                                null,
                                null,
                                Instant.now().minusSeconds(30),
                                null);

                when(repository.findById(eventId, recipientKey))
                                .thenReturn(Optional.of(expiredDelivery));

                when(repository.updateIfUnchanged(any(), any()))
                                .thenReturn(true);

                when(customerContactPort.findByCustomerId("customer-001"))
                                .thenReturn(Optional.of(
                                                new CustomerContactPort.CustomerContact(
                                                                "customer-001",
                                                                "test@example.com",
                                                                "en")));

                when(sender.send(any(), anyString(), anyString(), anyString()))
                                .thenReturn("RECOVERED-001");

                service.process(createEvent());

                ArgumentCaptor<NotificationDelivery> captor = ArgumentCaptor.forClass(NotificationDelivery.class);

                verify(repository, times(2))
                                .updateIfUnchanged(any(), captor.capture());

                var result = captor.getValue();

                assertEquals(DeliveryStatus.SENT, result.status());
                assertEquals(2, result.attemptCount());
                assertEquals("RECOVERED-001", result.providerMessageId());

                verify(sender, times(1))
                                .send(any(), anyString(), anyString(), anyString());
        }

        @Test
        void shouldNotProcessWhileLeaseIsActive() {

                var activeDelivery = new NotificationDelivery(
                                eventId,
                                recipientKey,
                                "order-001",
                                "customer-001",
                                NotificationChannel.EMAIL,
                                "ORDER_CREATED",
                                "en",
                                DeliveryStatus.PROCESSING,
                                1,
                                null,
                                null,
                                Instant.now().plusSeconds(90),
                                null);

                when(repository.findById(eventId, recipientKey))
                                .thenReturn(Optional.of(activeDelivery));

                assertThrows(DeliveryRetryException.class,
                                () -> service.process(createEvent()));

                verifyNoInteractions(sender, customerContactPort);

                verify(repository, never())
                                .updateIfUnchanged(any(), any());
        }

        @Test
        void shouldNotSendWhenConcurrentClaimFails() {

                when(repository.findById(eventId, recipientKey))
                                .thenReturn(Optional.of(
                                                createDelivery(DeliveryStatus.PENDING, 0)));

                when(repository.updateIfUnchanged(any(), any()))
                                .thenReturn(false);

                assertThrows(DeliveryRetryException.class,
                                () -> service.process(createEvent()));

                verifyNoInteractions(sender, customerContactPort);
        }
}
