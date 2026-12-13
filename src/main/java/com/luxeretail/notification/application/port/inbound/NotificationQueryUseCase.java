package com.luxeretail.notification.application.port.inbound;

import com.luxeretail.notification.domain.NotificationDelivery;
import java.util.List;

public interface NotificationQueryUseCase {

    List<NotificationDelivery> findByEventId(String eventId);

    /** Deliveries for the back office: unsent ones first, then the newest sent. */
    List<NotificationDelivery> findRecent();
}
