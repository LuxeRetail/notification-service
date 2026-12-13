package com.luxeretail.notification.infrastructure.messaging;

import com.luxeretail.notification.infrastructure.client.ServiceTokenProvider;
import com.luxeretail.notification.infrastructure.client.UserServiceClient;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.handler.DefaultTracingObservationHandler;
import io.micrometer.tracing.handler.PropagatingSenderTracingObservationHandler;
import io.micrometer.tracing.otel.bridge.OtelCurrentTraceContext;
import io.micrometer.tracing.otel.bridge.OtelPropagator;
import io.micrometer.tracing.otel.bridge.OtelTracer;
import io.micrometer.tracing.propagation.Propagator;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.propagation.ContextPropagators;
import io.opentelemetry.sdk.trace.ReadWriteSpan;
import io.opentelemetry.sdk.trace.ReadableSpan;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.SpanProcessor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

/** A message handled by the polling task must stay on the order's trace. */
class OrderEventTraceTest {
    private static final String RESPONSE =
            "{\"customerId\":\"cust-1\",\"contactEmail\":\"buyer@example.com\",\"locale\":\"en\"}";
    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";

    private final List<ReadableSpan> finished = new CopyOnWriteArrayList<>();
    private final SdkTracerProvider provider = SdkTracerProvider.builder().addSpanProcessor(new SpanProcessor() {
        @Override public void onStart(Context parent, ReadWriteSpan span) { }
        @Override public boolean isStartRequired() { return false; }
        @Override public void onEnd(ReadableSpan span) { finished.add(span); }
        @Override public boolean isEndRequired() { return true; }
    }).build();
    private final io.opentelemetry.api.trace.Tracer otel = provider.get("test");
    private final Tracer tracer = new OtelTracer(otel, new OtelCurrentTraceContext(), event -> { });
    private final Propagator propagator = new OtelPropagator(
            ContextPropagators.create(W3CTraceContextPropagator.getInstance()), otel);
    private final ObservationRegistry observations = ObservationRegistry.create();
    private final List<String> received = new CopyOnWriteArrayList<>();
    private HttpServer server;
    private String baseUrl;

    @BeforeEach
    void start() throws Exception {
        observations.observationConfig().observationHandler(new ObservationHandler.FirstMatchingCompositeObservationHandler(
                new PropagatingSenderTracingObservationHandler<>(tracer, propagator),
                new DefaultTracingObservationHandler(tracer)));
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            received.add(String.valueOf(exchange.getRequestHeaders().getFirst("traceparent")));
            byte[] body = RESPONSE.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        server.stop(0);
        provider.close();
    }

    @Test
    void customerLookupDuringHandlingBelongsToTheOrderTrace() {
        var users = new UserServiceClient(baseUrl,
                new ServiceTokenProvider("local-test-token", "", "", "", ""), observations);
        var poll = Observation.start("task poll", observations);
        try (var scope = poll.openScope()) {
            new OrderEventTrace(tracer, propagator).process(
                    "00-" + TRACE_ID + "-00f067aa0ba902b7-01",
                    () -> users.findByCustomerId("cust-1"));
        } finally {
            poll.stop();
        }

        assertTrue(received.get(0).contains(TRACE_ID), received.get(0));
        var consumer = finished.stream().filter(span -> span.getName().equals("order-events process")).findFirst().orElseThrow();
        assertEquals("00f067aa0ba902b7", consumer.getParentSpanContext().getSpanId());
    }

    @Test
    void messageWithoutATraceIsStillHandled() {
        var handled = new java.util.concurrent.atomic.AtomicBoolean();
        new OrderEventTrace(tracer, propagator).process(null, () -> handled.set(true));

        assertTrue(handled.get());
    }
}
