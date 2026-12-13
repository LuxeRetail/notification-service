package com.luxeretail.notification.application.port.outbound;

import com.luxeretail.notification.domain.NotificationDelivery;

import java.util.List;
import java.util.Optional;

public interface NotificationRepository {

    boolean createIfAbsent(NotificationDelivery delivery);

    Optional<NotificationDelivery> findById(
            String eventId,
            String channelRecipientKey
    );

    List<NotificationDelivery> findByEventId(String eventId);

    /** Up to {@code limit} deliveries across all events, in no particular order. */
    List<NotificationDelivery> findAll(int limit);

    boolean updateIfUnchanged(
            NotificationDelivery expected,
            NotificationDelivery updated
    );
}