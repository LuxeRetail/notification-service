package com.luxeretail.notification.infrastructure.client;

import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class UserServiceClientTest {

    private HttpServer server;
    private UserServiceClient client;

    private final AtomicInteger status =
            new AtomicInteger(200);

    private final AtomicReference<String> authorization =
            new AtomicReference<>();

    private final AtomicReference<String> responseBody =
            new AtomicReference<>("""
                    {
                      "customerId": "cust-001",
                      "contactEmail": "customer@example.com",
                      "locale": "en"
                    }
                    """);

    @BeforeEach
    void setUp() throws Exception {

        server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0), 0);

        server.createContext(
                "/api/users/customers/cust-001", exchange -> {

            authorization.set(exchange.getRequestHeaders()
                    .getFirst("Authorization"));

            byte[] response = responseBody.get()
                    .getBytes(StandardCharsets.UTF_8);

            exchange.getResponseHeaders()
                    .set("Content-Type", "application/json");

            exchange.sendResponseHeaders(
                    status.get(), response.length);

            try (var output = exchange.getResponseBody()) {
                output.write(response);
            }
        });

        server.start();

        String baseUrl = "http://127.0.0.1:"
                + server.getAddress().getPort();

        client = new UserServiceClient(
                baseUrl,
                () -> "test-m2m-token"
        );
    }

    @AfterEach
    void tearDown() {

        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void shouldRetrieveCustomerUsingBearerToken() {

        var contact = client.findByCustomerId("cust-001")
                .orElseThrow();

        assertEquals("cust-001", contact.customerId());
        assertEquals("customer@example.com", contact.email());
        assertEquals("en", contact.locale());

        assertEquals("Bearer test-m2m-token",
                authorization.get());
    }

    @Test
    void shouldReturnEmptyForUnknownCustomer() {

        status.set(404);

        assertTrue(client.findByCustomerId("cust-001")
                .isEmpty());
    }

    @Test
    void shouldRejectMismatchedCustomerId() {

        responseBody.set("""
                {
                  "customerId": "different-customer",
                  "contactEmail": "customer@example.com",
                  "locale": "en"
                }
                """);

        assertThrows(IllegalStateException.class,
                () -> client.findByCustomerId("cust-001"));
    }

    @Test
    void shouldRejectInvalidEmailAddress() {

        responseBody.set("""
                {
                  "customerId": "cust-001",
                  "contactEmail": "invalid-email",
                  "locale": "en"
                }
                """);

        assertThrows(IllegalStateException.class,
                () -> client.findByCustomerId("cust-001"));
    }

    @Test
    void shouldPropagateAuthenticationFailure() {

        status.set(401);

        assertThrows(
                org.springframework.web.client
                        .HttpClientErrorException.Unauthorized.class,
                () -> client.findByCustomerId("cust-001"));
    }
}