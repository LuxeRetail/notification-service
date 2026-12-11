package com.luxeretail.notification.application.port.outbound;

import java.util.Optional;

public interface CustomerContactPort {

    Optional<CustomerContact> findByCustomerId(String customerId);

    record CustomerContact(
            String customerId,
            String email,
            String locale
    ) {
    }
}
