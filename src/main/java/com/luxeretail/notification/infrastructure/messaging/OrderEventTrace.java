package com.luxeretail.notification.infrastructure.messaging;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Map;

/** Resumes the order-service trace carried on an order event message. */
@Component
public class OrderEventTrace {

    static final String TRACEPARENT = "traceparent";

    private final Tracer tracer;
    private final Propagator propagator;

    @Autowired
    public OrderEventTrace(ObjectProvider<Tracer> tracer, ObjectProvider<Propagator> propagator) {
        this(tracer.getIfAvailable(() -> Tracer.NOOP), propagator.getIfAvailable(() -> Propagator.NOOP));
    }

    OrderEventTrace(Tracer tracer, Propagator propagator) {
        this.tracer = tracer;
        this.propagator = propagator;
    }

    /** Runs the handling of one message inside the sender's trace, if it sent one. */
    void process(String traceparent, Runnable handling) {
        if (traceparent == null || traceparent.isBlank()) {
            handling.run();
            return;
        }
        Span span = propagator.extract(Map.of(TRACEPARENT, traceparent), (map, key) -> map.get(key))
                .name("order-events process")
                .kind(Span.Kind.CONSUMER)
                .start();
        try (var scope = tracer.withSpan(span)) {
            handling.run();
        } finally {
            span.end();
        }
    }
}
