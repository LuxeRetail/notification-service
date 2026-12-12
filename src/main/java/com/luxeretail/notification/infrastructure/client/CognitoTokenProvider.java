package com.luxeretail.notification.infrastructure.client;

import com.fasterxml.jackson.annotation.JsonProperty;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.Objects;

@Component
@Profile("prod")
public class CognitoTokenProvider implements ServiceTokenProvider {

        private final RestClient client;
        private final String tokenUrl;
        private final String clientId;
        private final String clientSecret;
        private final String scope;

        private String cachedToken;
        private Instant expiresAt = Instant.EPOCH;

        public CognitoTokenProvider(
                        @Value("${app.user-service.m2m.token-url}") String tokenUrl,
                        @Value("${app.user-service.m2m.client-id}") String clientId,
                        @Value("${app.user-service.m2m.client-secret}") String clientSecret,
                        @Value("${app.user-service.m2m.scope}") String scope) {
                this.tokenUrl = Objects.requireNonNull(tokenUrl);
                this.clientId = Objects.requireNonNull(clientId);
                this.clientSecret = Objects.requireNonNull(clientSecret);
                this.scope = scope;

                var factory = new SimpleClientHttpRequestFactory();
                factory.setConnectTimeout(3000);
                factory.setReadTimeout(5000);

                this.client = RestClient.builder()
                                .requestFactory(factory)
                                .build();
        }

        @Override
        public synchronized String getAccessToken() {

                if (cachedToken != null
                                && Instant.now().isBefore(expiresAt)) {
                        return cachedToken;
                }

                var form = new LinkedMultiValueMap<String, String>();
                form.add("grant_type", "client_credentials");
                form.add("scope", scope);

                Instant requestedAt = Instant.now();

                TokenResponse response;

                try {
                        response = client.post()
                                        .uri(Objects.requireNonNull(tokenUrl))
                                        .headers(headers -> headers.setBasicAuth(
                                                        Objects.requireNonNull(clientId),
                                                        Objects.requireNonNull(clientSecret)))
                                        .contentType(Objects.requireNonNull(
                                                        MediaType.APPLICATION_FORM_URLENCODED))
                                        .body(form)
                                        .retrieve()
                                        .body(TokenResponse.class);

                } catch (RuntimeException exception) {
                        throw new IllegalStateException(
                                        "Cognito M2M token request failed");
                }

                if (response == null
                                || response.accessToken() == null
                                || response.accessToken().isBlank()
                                || response.expiresIn() <= 0) {

                        throw new IllegalStateException(
                                        "Invalid Cognito token response");
                }

                long refreshBuffer = Math.min(
                                60, response.expiresIn() / 10);

                expiresAt = requestedAt.plusSeconds(
                                response.expiresIn() - refreshBuffer);

                if (!Instant.now().isBefore(expiresAt)) {
                        throw new IllegalStateException(
                                        "Cognito token expired during request");
                }

                cachedToken = response.accessToken();

                return cachedToken;
        }

        public record TokenResponse(
                        @JsonProperty("access_token") String accessToken,
                        @JsonProperty("expires_in") long expiresIn) {
        }
}