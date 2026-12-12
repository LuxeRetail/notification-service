package com.luxeretail.notification.infrastructure.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.util.*;
import software.amazon.awssdk.services.sqs.model.*;
import static org.junit.jupiter.api.Assertions.*;

class EventContractTest {
    ObjectMapper mapper = new ObjectMapper();
    Map<String, Object> body() {
        return new HashMap<>(Map.of("eventId", "11111111-2222-3333-4444-555555555555", "schemaVersion", 1,
                "eventType", "OrderCreated", "orderId", "22222222-2222-3333-4444-555555555555",
                "orderNumber", "LR-TEST", "customerId", "cust-1", "currency", "USD", "totalMinor", 1000,
                "source", "order-service", "occurredAt", "2026-12-12T00:00:00Z"));
    }
    Message message(Map<String, Object> body) throws Exception {
        body.putIfAbsent("correlationId", body.get("orderId"));
        var attributes = new HashMap<String, MessageAttributeValue>();
        for (String key : List.of("eventId", "eventType", "orderId", "schemaVersion", "correlationId")) {
            attributes.put(key, MessageAttributeValue.builder().dataType("String").stringValue(body.get(key).toString()).build());
        }
        return Message.builder().body(mapper.writeValueAsString(body)).messageAttributes(attributes).build();
    }
    SqsOrderEventConsumer consumer() { return new SqsOrderEventConsumer(null, null, mapper, null); }
    @Test void acceptsVersionedEventWithMatchingAttributes() throws Exception {
        assertEquals("OrderCreated", consumer().parseEvent(message(body())).eventType());
    }
    @Test void rejectsMalformedUnsupportedAndMismatchedEvents() throws Exception {
        var body = body(); body.put("schemaVersion", 2);
        assertThrows(IllegalArgumentException.class, () -> consumer().parseEvent(message(body)));
        body.put("schemaVersion", 1); body.put("totalMinor", -1);
        assertThrows(IllegalArgumentException.class, () -> consumer().parseEvent(message(body)));
        body.put("totalMinor", 1); body.put("eventType", "Unsupported");
        assertThrows(IllegalArgumentException.class, () -> consumer().parseEvent(message(body)));
        var valid = message(body());
        var mismatch = valid.toBuilder().messageAttributes(Map.of("eventId", MessageAttributeValue.builder().stringValue("different").dataType("String").build())).build();
        assertThrows(IllegalArgumentException.class, () -> consumer().parseEvent(mismatch));
    }
}
