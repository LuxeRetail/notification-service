package com.luxeretail.notification.presentation.rest;

import com.luxeretail.notification.application.port.inbound.NotificationQueryUseCase;
import com.luxeretail.notification.domain.NotificationDelivery;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.util.List;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationQueryUseCase queryUseCase;

    public NotificationController(
            NotificationQueryUseCase queryUseCase
    ) {
        this.queryUseCase = queryUseCase;
    }

    @GetMapping
    public List<NotificationDelivery> getRecent() {
        return queryUseCase.findRecent();
    }

    @GetMapping("/events/{eventId}")
    public List<NotificationDelivery> getDeliveries(
            @PathVariable String eventId
    ) {

        List<NotificationDelivery> deliveries =
                queryUseCase.findByEventId(eventId);

        if (deliveries.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Notification deliveries not found"
            );
        }

        return deliveries;
    }
}