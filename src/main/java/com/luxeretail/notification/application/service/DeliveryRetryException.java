package com.luxeretail.notification.application.service;

/** A durable delivery is not finished; retain its queue message until this delay. */
public final class DeliveryRetryException extends RuntimeException {
    private final int retryAfterSeconds;
    public DeliveryRetryException(String message, int seconds) {
        super(message);
        retryAfterSeconds = Math.max(1, Math.min(43200, seconds));
    }
    public int retryAfterSeconds() { return retryAfterSeconds; }
}
