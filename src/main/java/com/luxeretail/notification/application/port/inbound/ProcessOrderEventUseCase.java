package com.luxeretail.notification.application.port.inbound;

import com.luxeretail.notification.application.dto.OrderEvent;

public interface ProcessOrderEventUseCase {

    void process(OrderEvent event);
}