package com.luxeretail.notification.infrastructure.persistence.dynamodb;

import com.luxeretail.notification.application.port.outbound.NotificationRepository;
import com.luxeretail.notification.domain.DeliveryStatus;
import com.luxeretail.notification.domain.NotificationChannel;
import com.luxeretail.notification.domain.NotificationDelivery;
import com.luxeretail.notification.infrastructure.config.AwsProperties;

import org.springframework.stereotype.Repository;

import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class DynamoDbNotificationRepository
        implements NotificationRepository {

    private final DynamoDbClient dynamoDb;
    private final String tableName;

    public DynamoDbNotificationRepository(
            DynamoDbClient dynamoDb,
            AwsProperties properties
    ) {
        this.dynamoDb = dynamoDb;
        this.tableName = properties.dynamodb().tableName();
    }

    @Override
    public boolean createIfAbsent(NotificationDelivery delivery) {

        try {

            dynamoDb.putItem(request -> request
                    .tableName(tableName)
                    .item(toItem(delivery))
                    .conditionExpression(
                            "attribute_not_exists(event_id) AND " +
                            "attribute_not_exists(channel_recipient_key)"
                    ));

            return true;

        } catch (ConditionalCheckFailedException exception) {
            return false;
        }
    }

    @Override
    public Optional<NotificationDelivery> findById(
            String eventId,
            String channelRecipientKey
    ) {

        var response = dynamoDb.getItem(request -> request
                .tableName(tableName)
                .key(Map.of(
                        "event_id", string(eventId),
                        "channel_recipient_key",
                        string(channelRecipientKey)
                ))
                .consistentRead(true));

        if (!response.hasItem()) {
            return Optional.empty();
        }

        return Optional.of(fromItem(response.item()));
    }

    @Override
    public List<NotificationDelivery> findByEventId(String eventId) {

        QueryRequest request = QueryRequest.builder()
                .tableName(tableName)
                .keyConditionExpression("event_id = :eventId")
                .expressionAttributeValues(Map.of(
                        ":eventId", string(eventId)
                ))
                .consistentRead(true)
                .build();

        List<NotificationDelivery> deliveries = new ArrayList<>();

        for (QueryResponse response :
                dynamoDb.queryPaginator(request)) {

            response.items().forEach(item ->
                    deliveries.add(fromItem(item)));
        }

        return deliveries;
    }

    @Override
    public List<NotificationDelivery> findAll(int limit) {

        List<NotificationDelivery> deliveries = new ArrayList<>();

        for (var page : dynamoDb.scanPaginator(request -> request.tableName(tableName))) {
            for (var item : page.items()) {
                if (deliveries.size() == limit) {
                    return deliveries;
                }
                deliveries.add(fromItem(item));
            }
        }

        return deliveries;
    }

    @Override
    public boolean updateIfUnchanged(
            NotificationDelivery expected,
            NotificationDelivery updated
    ) {

        if (!expected.eventId().equals(updated.eventId())
                || !expected.channelRecipientKey()
                .equals(updated.channelRecipientKey())) {

            throw new IllegalArgumentException(
                    "Delivery keys cannot be changed"
            );
        }

        try {

            dynamoDb.putItem(request -> request
                    .tableName(tableName)
                    .item(toItem(updated))
                    .conditionExpression(
                            "#status = :status AND " +
                            "attempt_count = :attempt"
                    )
                    .expressionAttributeNames(Map.of(
                            "#status", "status"
                    ))
                    .expressionAttributeValues(Map.of(
                            ":status", string(expected.status().name()),
                            ":attempt", number(expected.attemptCount())
                    )));

            return true;

        } catch (ConditionalCheckFailedException exception) {
            return false;
        }
    }

    private Map<String, AttributeValue> toItem(
            NotificationDelivery delivery
    ) {

        Map<String, AttributeValue> item = new HashMap<>();

        item.put("event_id", string(delivery.eventId()));

        item.put("channel_recipient_key",
                string(delivery.channelRecipientKey()));

        item.put("order_id", string(delivery.orderId()));
        item.put("customer_id", string(delivery.customerId()));
        item.put("channel", string(delivery.channel().name()));
        item.put("template_code", string(delivery.templateCode()));
        item.put("locale", string(delivery.locale()));
        item.put("status", string(delivery.status().name()));
        item.put("attempt_count", number(delivery.attemptCount()));

        putOptional(item, "provider_message_id",
                delivery.providerMessageId());

        putOptional(item, "last_error_code",
                delivery.lastErrorCode());

        putOptional(item, "next_attempt_at",
                delivery.nextAttemptAt() == null
                        ? null
                        : delivery.nextAttemptAt().toString());

        putOptional(item, "sent_at",
                delivery.sentAt() == null
                        ? null
                        : delivery.sentAt().toString());

        return item;
    }

    private NotificationDelivery fromItem(
            Map<String, AttributeValue> item
    ) {

        return new NotificationDelivery(
                readString(item, "event_id"),
                readString(item, "channel_recipient_key"),
                readString(item, "order_id"),
                readString(item, "customer_id"),

                NotificationChannel.valueOf(
                        readString(item, "channel")),

                readString(item, "template_code"),
                readString(item, "locale"),

                DeliveryStatus.valueOf(
                        readString(item, "status")),

                Integer.parseInt(
                        item.get("attempt_count").n()),

                readString(item, "provider_message_id"),
                readString(item, "last_error_code"),
                readInstant(item, "next_attempt_at"),
                readInstant(item, "sent_at")
        );
    }

    private AttributeValue string(String value) {
        return AttributeValue.builder()
                .s(value)
                .build();
    }

    private AttributeValue number(int value) {
        return AttributeValue.builder()
                .n(String.valueOf(value))
                .build();
    }

    private void putOptional(
            Map<String, AttributeValue> item,
            String key,
            String value
    ) {

        if (value != null) {
            item.put(key, string(value));
        }
    }

    private String readString(
            Map<String, AttributeValue> item,
            String key
    ) {

        AttributeValue value = item.get(key);

        return value == null ? null : value.s();
    }

    private Instant readInstant(
            Map<String, AttributeValue> item,
            String key
    ) {

        String value = readString(item, key);

        return value == null ? null : Instant.parse(value);
    }
}