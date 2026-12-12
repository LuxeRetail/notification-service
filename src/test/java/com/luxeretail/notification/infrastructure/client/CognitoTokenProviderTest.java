package com.luxeretail.notification.infrastructure.client;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class CognitoTokenProviderTest {

    private HttpServer server;
    private String tokenUrl;

    private final AtomicInteger requests =
            new AtomicInteger();

    private final AtomicInteger status =
            new AtomicInteger(200);

    private final AtomicReference<String> requestBody =
            new AtomicReference<>();

    private final AtomicReference<String> authorization =
            new AtomicReference<>();

    private final AtomicReference<String> responseBody =
            new AtomicReference<>(
                    """
                    {
                      "access_token": "test-access-token",
                      "expires_in": 3600
                    }
                    """
            );

    @BeforeEach
    void setUp() throws Exception {

        server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0), 0);

        server.createContext("/oauth2/token", exchange -> {

            requests.incrementAndGet();

            authorization.set(exchange.getRequestHeaders()
                    .getFirst("Authorization"));

            requestBody.set(new String(
                    exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8));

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

        tokenUrl = "http://127.0.0.1:"
                + server.getAddress().getPort()
                + "/oauth2/token";
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    private CognitoTokenProvider provider() {

        return new CognitoTokenProvider(
                tokenUrl,
                "test-client",
                "test-secret",
                "luxeretail-users/customers.read"
        );
    }

    @Test
    void shouldRequestTokenUsingClientCredentials() {

        assertEquals("test-access-token",
                provider().getAccessToken());

        assertTrue(requestBody.get()
                .contains("grant_type=client_credentials"));

        assertTrue(requestBody.get()
                .contains("scope=luxeretail-users%2Fcustomers.read"));

        String expected = "Basic " + Base64.getEncoder()
                .encodeToString("test-client:test-secret"
                        .getBytes(StandardCharsets.UTF_8));

        assertEquals(expected, authorization.get());
    }

    @Test
    void shouldReuseCachedToken() {

        var provider = provider();

        assertEquals("test-access-token",
                provider.getAccessToken());

        assertEquals("test-access-token",
                provider.getAccessToken());

        assertEquals(1, requests.get());
    }

    @Test
    void shouldRejectFailedTokenRequest() {

        status.set(401);

        assertThrows(IllegalStateException.class,
                () -> provider().getAccessToken());
    }

    @Test
    void shouldRejectInvalidTokenResponse() {

        responseBody.set("""
                {
                  "access_token": "",
                  "expires_in": 0
                }
                """);

        assertThrows(IllegalStateException.class,
                () -> provider().getAccessToken());
    }

    @Test
    void shouldRenewExpiredToken() throws Exception {

        responseBody.set("""
                {
                  "access_token": "first-token",
                  "expires_in": 1
                }
                """);

        var provider = provider();

        assertEquals("first-token",
                provider.getAccessToken());

        Thread.sleep(1200);

        responseBody.set("""
                {
                  "access_token": "renewed-token",
                  "expires_in": 3600
                }
                """);

        assertEquals("renewed-token",
                provider.getAccessToken());

        assertEquals(2, requests.get());
    }
}