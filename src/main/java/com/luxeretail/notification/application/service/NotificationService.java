package com.luxeretail.notification.application.service;

import com.luxeretail.notification.application.dto.OrderEvent;
import com.luxeretail.notification.application.port.inbound.NotificationQueryUseCase;
import com.luxeretail.notification.application.port.inbound.ProcessOrderEventUseCase;
import com.luxeretail.notification.application.port.outbound.CustomerContactPort;
import com.luxeretail.notification.application.port.outbound.NotificationRepository;
import com.luxeretail.notification.application.port.outbound.NotificationSender;
import com.luxeretail.notification.domain.DeliveryStatus;
import com.luxeretail.notification.domain.NotificationChannel;
import com.luxeretail.notification.domain.NotificationDelivery;

import java.time.Instant;
import java.util.List;

public class NotificationService implements
                ProcessOrderEventUseCase,
                NotificationQueryUseCase {

        private static final int MAX_ATTEMPTS = 3;
        private static final int PROCESSING_TIMEOUT_SECONDS = 120;

        private final NotificationRepository repository;
        private final NotificationSender sender;
        private final CustomerContactPort customerContactPort;

        public NotificationService(
                        NotificationRepository repository,
                        NotificationSender sender,
                        CustomerContactPort customerContactPort) {
                this.repository = repository;
                this.sender = sender;
                this.customerContactPort = customerContactPort;
        }

        @Override
        public void process(OrderEvent event) {

                validate(event);

                NotificationTemplate template = NotificationTemplate.from(event);

                // One recipient per event/channel. A conflicting customer cannot bypass event deduplication.
                String recipientKey = "EMAIL";

                NotificationDelivery initial = new NotificationDelivery(
                                event.eventId(),
                                recipientKey,
                                event.orderId(),
                                event.customerId(),
                                NotificationChannel.EMAIL,
                                template.code(),
                                "en",
                                DeliveryStatus.PENDING,
                                0,
                                null,
                                null,
                                null,
                                null);

                repository.createIfAbsent(initial);

                NotificationDelivery current = repository
                                .findById(event.eventId(), recipientKey)
                                .orElseThrow();

                if (!current.orderId().equals(event.orderId()) || !current.customerId().equals(event.customerId())
                                || !current.templateCode().equals(template.code())) {
                        throw new IllegalArgumentException("Event ID already belongs to different event data");
                }

                if (current.status() == DeliveryStatus.SENT) {
                        return;
                }

                if (current.status() == DeliveryStatus.PROCESSING) {

                        if (current.nextAttemptAt() == null
                                        || current.nextAttemptAt().isAfter(Instant.now())) {

                                throw new DeliveryRetryException("Delivery already processing", remaining(current.nextAttemptAt()));
                        }
                }

                if (current.attemptCount() >= MAX_ATTEMPTS) {
                        throw new DeliveryRetryException("Maximum delivery attempts reached; awaiting queue dead-letter redrive", 60);
                }

                if (current.nextAttemptAt() != null
                                && current.nextAttemptAt().isAfter(Instant.now())) {
                        throw new DeliveryRetryException("Retry not due yet", remaining(current.nextAttemptAt()));
                }

                NotificationDelivery processing = changeStatus(
                                current,
                                DeliveryStatus.PROCESSING,
                                current.attemptCount() + 1,
                                null,
                                null,
                                Instant.now().plusSeconds(PROCESSING_TIMEOUT_SECONDS),
                                null);

                if (!repository.updateIfUnchanged(current, processing)) {
                        throw new DeliveryRetryException("Concurrent delivery update", 120);
                }

                String providerId;

                try {
                        CustomerContactPort.CustomerContact contact = customerContactPort
                                        .findByCustomerId(event.customerId())
                                        .orElseThrow(() -> new IllegalStateException(
                                                        "Customer contact not found"));

                        if (contact.email() == null
                                        || contact.email().isBlank()) {
                                throw new IllegalStateException(
                                                "Customer email not available");
                        }

                        providerId = sender.send(
                                        NotificationChannel.EMAIL,
                                        contact.email(),
                                        template.subject(),
                                        template.message());

                } catch (RuntimeException exception) {

                        Instant nextAttempt = processing.attemptCount() < MAX_ATTEMPTS
                                        ? Instant.now().plusSeconds(60L * processing.attemptCount())
                                        : null;

                        NotificationDelivery failed = changeStatus(
                                        processing,
                                        DeliveryStatus.FAILED,
                                        processing.attemptCount(),
                                        null,
                                        "DELIVERY_FAILED",
                                        nextAttempt,
                                        null);

                        if (!repository.updateIfUnchanged(processing, failed)) {
                                throw new IllegalStateException(
                                                "Failed to persist delivery failure",
                                                exception);
                        }

                        throw new DeliveryRetryException("Delivery failed; queue retry required", 60 * processing.attemptCount());
                }

                NotificationDelivery sent = changeStatus(
                                processing,
                                DeliveryStatus.SENT,
                                processing.attemptCount(),
                                providerId,
                                null,
                                null,
                                Instant.now());

                if (!repository.updateIfUnchanged(processing, sent)) {
                        throw new IllegalStateException(
                                        "Failed to persist sent status");
                }
        }

        @Override
        public List<NotificationDelivery> findByEventId(String eventId) {
                return repository.findByEventId(eventId);
        }

        private NotificationDelivery changeStatus(
                        NotificationDelivery delivery,
                        DeliveryStatus status,
                        int attempts,
                        String providerId,
                        String errorCode,
                        Instant nextAttempt,
                        Instant sentAt) {
                return new NotificationDelivery(
                                delivery.eventId(),
                                delivery.channelRecipientKey(),
                                delivery.orderId(),
                                delivery.customerId(),
                                delivery.channel(),
                                delivery.templateCode(),
                                delivery.locale(),
                                status,
                                attempts,
                                providerId,
                                errorCode,
                                nextAttempt,
                                sentAt);
        }

        private void validate(OrderEvent event) {

                if (event == null
                                || isBlank(event.eventId())
                                || isBlank(event.eventType())
                                || isBlank(event.orderId())
                                || isBlank(event.orderNumber())
                                || isBlank(event.customerId())) {

                        throw new IllegalArgumentException(
                                        "Invalid order event");
                }
        }

        private boolean isBlank(String value) {
                return value == null || value.isBlank();
        }

        private static int remaining(Instant due) {
                return due == null ? PROCESSING_TIMEOUT_SECONDS
                        : Math.max(1, (int) java.time.Duration.between(Instant.now(), due).getSeconds() + 1);
        }
}
