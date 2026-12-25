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
        private static final int MAX_LISTED = 500;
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
                if ("DELIVERY_OUTCOME_UNKNOWN".equals(current.lastErrorCode())) {
                        throw new IllegalArgumentException("Delivery outcome requires provider reconciliation before replay");
                }

                if (current.status() == DeliveryStatus.PROCESSING) {

                        if (current.nextAttemptAt() == null
                                        || current.nextAttemptAt().isAfter(Instant.now())) {

                                throw new DeliveryRetryException("Delivery already processing", remaining(current.nextAttemptAt()));
                        }
                        quarantineUncertain(current);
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
                boolean sending = false;

                try {
                        CustomerContactPort.CustomerContact contact = customerContactPort
                                        .findByCustomerId(event.customerId())
                                        .orElseThrow(() -> new IllegalArgumentException(
                                                        "Customer contact not found"));

                        if (contact.email() == null
                                        || contact.email().isBlank()) {
                                throw new IllegalArgumentException(
                                                "Customer email not available");
                        }

                        sending = true;
                        providerId = sender.send(
                                        NotificationChannel.EMAIL,
                                        contact.email(),
                                        template.subject(),
                                        template.message());

                } catch (RuntimeException exception) {
                        // SES cannot deduplicate a send whose response was lost. Never
                        // automatically repeat an irreversible send with an unknown result.
                        if (sending && !(exception instanceof software.amazon.awssdk.core.exception.SdkServiceException response
                                && response.statusCode() >= 400 && response.statusCode() < 500)) {
                                quarantineUncertain(processing);
                        }

                        boolean permanent = exception instanceof IllegalArgumentException;
                        Instant nextAttempt = !permanent && processing.attemptCount() < MAX_ATTEMPTS
                                        ? Instant.now().plusSeconds(60L * processing.attemptCount())
                                        : null;

                        NotificationDelivery failed = changeStatus(
                                        processing,
                                        DeliveryStatus.FAILED,
                                        processing.attemptCount(),
                                        null,
                                        failureCode(exception),
                                        nextAttempt,
                                        null);

                        if (!repository.updateIfUnchanged(processing, failed)) {
                                throw new IllegalStateException(
                                                "Failed to persist delivery failure",
                                                exception);
                        }

                        if (permanent) { throw new IllegalArgumentException("Permanent delivery validation failure", exception); }
                        throw new DeliveryRetryException("Delivery failed; queue retry required", 60 * processing.attemptCount(), exception);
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

        private void quarantineUncertain(NotificationDelivery delivery) {
                var uncertain = changeStatus(delivery, DeliveryStatus.FAILED, delivery.attemptCount(),
                        null, "DELIVERY_OUTCOME_UNKNOWN", null, null);
                if (!repository.updateIfUnchanged(delivery, uncertain)) {
                        throw new DeliveryRetryException("Concurrent reconciliation update", 120);
                }
                throw new IllegalArgumentException("Delivery outcome unknown; reconcile provider evidence before replay");
        }

        @Override
        public List<NotificationDelivery> findByEventId(String eventId) {
                return repository.findByEventId(eventId);
        }

        @Override
        public List<NotificationDelivery> findRecent() {
                return repository.findAll(MAX_LISTED).stream()
                                .sorted(java.util.Comparator.comparing(
                                                NotificationDelivery::sentAt,
                                                java.util.Comparator.nullsFirst(java.util.Comparator.reverseOrder())))
                                .toList();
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

        private static String failureCode(RuntimeException exception) {
                if (exception instanceof software.amazon.awssdk.awscore.exception.AwsServiceException serviceError) {
                        String code = serviceError.awsErrorDetails() == null
                                        ? null
                                        : serviceError.awsErrorDetails().errorCode();
                        if (code != null && code.matches("[A-Za-z0-9_.-]{1,48}")) {
                                return "PROVIDER_" + code;
                        }
                        return "PROVIDER_HTTP_" + serviceError.statusCode();
                }
                return "DELIVERY_FAILED";
        }

        private static int remaining(Instant due) {
                return due == null ? PROCESSING_TIMEOUT_SECONDS
                        : Math.max(1, (int) java.time.Duration.between(Instant.now(), due).getSeconds() + 1);
        }
}
