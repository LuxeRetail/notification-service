package com.luxeretail.notification.infrastructure.messaging;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import com.luxeretail.notification.application.dto.OrderEvent;
import com.luxeretail.notification.application.port.inbound.ProcessOrderEventUseCase;
import com.luxeretail.notification.infrastructure.config.AwsProperties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import software.amazon.awssdk.awscore.exception.AwsServiceException;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.QueueDoesNotExistException;

@Component
@ConditionalOnProperty(
        name = "app.notification.consumer-enabled",
        havingValue = "true",
        matchIfMissing = false
)
public class SqsOrderEventConsumer {

    private static final Logger log =
            LoggerFactory.getLogger(SqsOrderEventConsumer.class);

    private final SqsClient sqsClient;
    private final AwsProperties properties;
    private final ObjectMapper objectMapper;
    private final ProcessOrderEventUseCase useCase;

    private final OrderEventTrace eventTrace;

    private String queueUrl;
    private String deadLetterUrl;

    public SqsOrderEventConsumer(
            SqsClient sqsClient,
            AwsProperties properties,
            ObjectMapper objectMapper,
            ProcessOrderEventUseCase useCase,
            OrderEventTrace eventTrace
    ) {
        this.eventTrace = eventTrace;
        this.sqsClient = sqsClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.useCase = useCase;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void announceConsumerReady() {
        log.info("Order event consumer enabled: queueName={}, sqsEndpoint={}",
                properties.sqs().queueName(),
                properties.sqs().endpoint() == null || properties.sqs().endpoint().isBlank()
                        ? "AWS regional endpoint"
                        : properties.sqs().endpoint());
    }

    @Scheduled(fixedDelayString =
            "${app.notification.poll-delay-ms:2000}")
    public void poll() {

        try {

            String url = resolveQueueUrl();

            var response = sqsClient.receiveMessage(request ->
                    request.queueUrl(url)
                            .maxNumberOfMessages(1)
                            .waitTimeSeconds(10)
                            .visibilityTimeout(180)
                            .messageAttributeNames("All")
                            .messageSystemAttributeNames(software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT));

            for (Message message : response.messages()) {
                var traceparent = message.messageAttributes().get(OrderEventTrace.TRACEPARENT);
                eventTrace.process(traceparent == null ? null : traceparent.stringValue(),
                        () -> processMessage(url, message));
            }

        } catch (QueueDoesNotExistException exception) {

            queueUrl = null;

            log.debug("Waiting for order-events queue");

        } catch (Exception exception) {

            log.warn("SQS polling failed: {}",
                    failureDetail(exception));
        }
    }

    private void processMessage(
            String url,
            Message message
    ) {

        try {

            OrderEvent event = parseEvent(message);

            useCase.process(event);

            sqsClient.deleteMessage(request ->
                    request.queueUrl(url)
                            .receiptHandle(message.receiptHandle()));

            log.info(
                    "Processed order event: eventId={}, type={}",
                    event.eventId(),
                    event.eventType()
            );

        } catch (Exception exception) {

            log.warn(
                    "Order event processing failed: messageId={}, error={}",
                    message.messageId(),
                    failureDetail(exception)
            );

            // Do not delete failed messages.
            // SQS makes them available for retry.
            int received = Integer.parseInt(message.attributes().getOrDefault(
                    software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT, "1"));
            boolean terminal = exception instanceof IllegalArgumentException
                    || exception instanceof tools.jackson.core.JacksonException || received >= 3;
            if (terminal) {
                try {
                    if (deadLetterUrl == null) {
                        deadLetterUrl = sqsClient.getQueueUrl(request -> request.queueName(properties.sqs().queueName() + "-dlq")).queueUrl();
                    }
                    var attributes = new java.util.HashMap<>(message.messageAttributes());
                    attributes.put("originalMessageId", software.amazon.awssdk.services.sqs.model.MessageAttributeValue.builder()
                            .dataType("String").stringValue(message.messageId()).build());
                    String dlq = deadLetterUrl;
                    sqsClient.sendMessage(request -> request.queueUrl(dlq).messageBody(message.body()).messageAttributes(attributes));
                    // Ack only after the quarantine copy was accepted. Crash recovery may duplicate DLQ copies, never lose one.
                    sqsClient.deleteMessage(request -> request.queueUrl(url).receiptHandle(message.receiptHandle()));
                    return;
                } catch (RuntimeException quarantineFailure) {
                    deadLetterUrl = null;
                    log.warn("Could not quarantine message {}: {}", message.messageId(), failureDetail(quarantineFailure));
                }
            }
            int delay = exception instanceof com.luxeretail.notification.application.service.DeliveryRetryException retry
                    ? retry.retryAfterSeconds() : 5;
            try {
                sqsClient.changeMessageVisibility(request -> request.queueUrl(url)
                        .receiptHandle(message.receiptHandle()).visibilityTimeout(delay));
            } catch (RuntimeException visibilityFailure) {
                log.warn("Could not defer failed message {}: {}", message.messageId(), failureDetail(visibilityFailure));
            }
        }
    }

    static String failureDetail(Throwable error) {
        StringBuilder detail = new StringBuilder();
        Throwable current = error;
        for (int depth = 0; current != null && depth < 5; depth++) {
            if (depth > 0) {
                detail.append(" <- ");
            }
            detail.append(describe(current));
            current = current.getCause() == current ? null : current.getCause();
        }
        return detail.toString();
    }

    private static String describe(Throwable error) {
        if (error instanceof AwsServiceException serviceError) {
            String code = serviceError.awsErrorDetails() == null
                    ? null
                    : serviceError.awsErrorDetails().errorCode();
            String message = serviceError.awsErrorDetails() == null
                    ? serviceError.getMessage()
                    : serviceError.awsErrorDetails().errorMessage();
            return error.getClass().getSimpleName()
                    + "(awsErrorCode=" + (code == null ? "unknown" : code)
                    + ", httpStatus=" + serviceError.statusCode()
                    + ", message=" + redact(message) + ")";
        }
        if (error instanceof org.springframework.web.client.RestClientResponseException responseError) {
            return error.getClass().getSimpleName()
                    + "(httpStatus=" + responseError.getStatusCode().value()
                    + ", message=" + redact(responseError.getMessage()) + ")";
        }
        String message = error.getMessage();
        return error.getClass().getSimpleName()
                + (message == null || message.isBlank() ? "" : ": " + redact(message));
    }

    private static String redact(String value) {
        if (value == null) {
            return "-";
        }
        String cleaned = value.replaceAll("\\s+", " ")
                .replaceAll("[^\\s@]+@[^\\s@]+\\.[^\\s@]+", "<email>");
        return cleaned.length() <= 500 ? cleaned : cleaned.substring(0, 500) + "...";
    }

    OrderEvent parseEvent(Message message)
            throws Exception {

        JsonNode body =
                objectMapper.readTree(message.body());

        var eventIdAttribute =
                message.messageAttributes().get("eventId");

        if (eventIdAttribute == null
                || eventIdAttribute.stringValue() == null
                || eventIdAttribute.stringValue().isBlank()) {

            throw new IllegalArgumentException(
                    "Missing eventId message attribute"
            );
        }

        if (body == null || !body.isObject() || !body.path("schemaVersion").isIntegralNumber()
                || body.path("schemaVersion").intValue() != 1) {
            throw new IllegalArgumentException("Unsupported order event schema version");
        }
        String eventId = text(body, "eventId");
        if (!eventIdAttribute.stringValue().equals(eventId)) {
            throw new IllegalArgumentException("Event ID body/attribute mismatch");
        }
        java.util.UUID.fromString(eventId);
        java.util.UUID.fromString(text(body, "orderId"));
        java.time.Instant.parse(text(body, "occurredAt"));
        String eventType = text(body, "eventType");
        if (!java.util.Set.of("OrderCreated", "OrderReserved", "OrderCancelled", "OrderReservationFailed").contains(eventType == null ? "" : eventType)
                || !"order-service".equals(text(body, "source"))
                || !text(body, "orderId").equals(text(body, "correlationId"))
                || text(body, "orderNumber") == null || text(body, "orderNumber").isBlank()
                || text(body, "customerId") == null || text(body, "customerId").isBlank()
                || text(body, "currency") == null || !text(body, "currency").matches("[A-Z]{3}")) {
            throw new IllegalArgumentException("Invalid order event envelope");
        }
        for (String field : java.util.List.of("eventType", "orderId", "schemaVersion", "correlationId")) {
            var attribute = message.messageAttributes().get(field);
            if (attribute == null || !body.path(field).asText().equals(attribute.stringValue())) {
                throw new IllegalArgumentException("Event message attribute mismatch: " + field);
            }
        }
        if ("OrderCreated".equals(eventType) && (!body.path("totalMinor").isIntegralNumber()
                || !body.path("totalMinor").canConvertToLong() || body.path("totalMinor").longValue() < 0)) {
            throw new IllegalArgumentException("Invalid event total");
        }

        return new OrderEvent(
                eventIdAttribute.stringValue(),
                text(body, "eventType"),
                text(body, "orderId"),
                text(body, "orderNumber"),
                text(body, "customerId"),
                text(body, "currency"),

                body.hasNonNull("totalMinor")
                        ? body.get("totalMinor").longValue()
                        : null,

                text(body, "status"),
                text(body, "reason")
        );
    }

    private String text(JsonNode node, String field) {

        return node.hasNonNull(field) && node.get(field).isTextual()
                ? node.get(field).textValue()
                : null;
    }

    private String resolveQueueUrl() {

        if (queueUrl == null) {

            queueUrl = sqsClient.getQueueUrl(request ->
                    request.queueName(
                            properties.sqs().queueName()
                    )).queueUrl();
        }

        return queueUrl;
    }
}
