package com.luxeretail.notification.infrastructure.messaging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.luxeretail.notification.application.dto.OrderEvent;
import com.luxeretail.notification.application.port.inbound.ProcessOrderEventUseCase;
import com.luxeretail.notification.infrastructure.config.AwsProperties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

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

    private String queueUrl;

    public SqsOrderEventConsumer(
            SqsClient sqsClient,
            AwsProperties properties,
            ObjectMapper objectMapper,
            ProcessOrderEventUseCase useCase
    ) {
        this.sqsClient = sqsClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.useCase = useCase;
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
                            .visibilityTimeout(120)
                            .messageAttributeNames("All"));

            for (Message message : response.messages()) {
                processMessage(url, message);
            }

        } catch (QueueDoesNotExistException exception) {

            queueUrl = null;

            log.debug("Waiting for order-events queue");

        } catch (Exception exception) {

            log.warn("SQS polling failed: {}",
                    exception.getClass().getSimpleName());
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
                    exception.getClass().getSimpleName()
            );

            // Do not delete failed messages.
            // SQS makes them available for retry.
        }
    }

    private OrderEvent parseEvent(Message message)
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

        return node.hasNonNull(field)
                ? node.get(field).asText()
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