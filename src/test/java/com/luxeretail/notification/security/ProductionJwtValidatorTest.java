package com.luxeretail.notification.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class ProductionJwtValidatorTest {

    private static final String ISSUER =
            "https://example.com/test-pool";

    private static final String CLIENT_ID =
            "test-user-client";

    private Jwt createToken(
            String issuer,
            String clientId,
            String tokenUse,
            Instant expiresAt
    ) {

        return Jwt.withTokenValue("test-token")
                .header("alg", "RS256")
                .issuer(issuer)
                .subject("test-user")
                .issuedAt(Instant.now().minusSeconds(600))
                .expiresAt(expiresAt)
                .claim("client_id", clientId)
                .claim("token_use", tokenUse)
                .build();
    }

    @Test
    void shouldAcceptValidAccessToken() {

        var token = createToken(
                ISSUER, CLIENT_ID, "access",
                Instant.now().plusSeconds(3600));

        assertFalse(SecurityConfig
                .productionJwtValidator(ISSUER, CLIENT_ID)
                .validate(token).hasErrors());
    }

    @Test
    void shouldRejectWrongIssuer() {

        var token = createToken(
                "https://example.com/wrong-pool",
                CLIENT_ID, "access",
                Instant.now().plusSeconds(3600));

        assertTrue(SecurityConfig
                .productionJwtValidator(ISSUER, CLIENT_ID)
                .validate(token).hasErrors());
    }

    @Test
    void shouldRejectWrongClientId() {

        var token = createToken(
                ISSUER, "wrong-client", "access",
                Instant.now().plusSeconds(3600));

        assertTrue(SecurityConfig
                .productionJwtValidator(ISSUER, CLIENT_ID)
                .validate(token).hasErrors());
    }

    @Test
    void shouldRejectIdToken() {

        var token = createToken(
                ISSUER, CLIENT_ID, "id",
                Instant.now().plusSeconds(3600));

        assertTrue(SecurityConfig
                .productionJwtValidator(ISSUER, CLIENT_ID)
                .validate(token).hasErrors());
    }

    @Test
    void shouldRejectExpiredToken() {

        var token = createToken(
                ISSUER, CLIENT_ID, "access",
                Instant.now().minusSeconds(300));

        assertTrue(SecurityConfig
                .productionJwtValidator(ISSUER, CLIENT_ID)
                .validate(token).hasErrors());
    }
}