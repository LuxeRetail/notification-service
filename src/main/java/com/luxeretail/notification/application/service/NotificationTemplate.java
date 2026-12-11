package com.luxeretail.notification.application.service;

import com.luxeretail.notification.application.dto.OrderEvent;

public record NotificationTemplate(
        String code,
        String subject,
        String message
) {

    public static NotificationTemplate from(OrderEvent event) {

        String order = event.orderNumber();

        return switch (event.eventType()) {

            case "OrderCreated" -> new NotificationTemplate(
                    "ORDER_CREATED",
                    "Order Received",
                    "We have received your order " + order + "."
            );

            case "OrderReserved" -> new NotificationTemplate(
                    "ORDER_RESERVED",
                    "Stock Reserved",
                    "Stock has been reserved for your order " + order + "."
            );

            case "OrderReservationFailed" -> new NotificationTemplate(
                    "ORDER_FAILED",
                    "Order Reservation Failed",
                    "We could not reserve stock for your order " + order + "."
            );

            case "OrderCancelled" -> new NotificationTemplate(
                    "ORDER_CANCELLED",
                    "Order Cancelled",
                    "Your order " + order + " has been cancelled."
            );

            default -> throw new IllegalArgumentException(
                    "Unsupported event type: " + event.eventType()
            );
        };
    }
}
