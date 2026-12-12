package com.luxeretail.notification.infrastructure.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.luxeretail.notification.application.port.outbound.CustomerContactPort;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

import java.util.Optional;
import java.util.Objects;

@Component
public class UserServiceClient implements CustomerContactPort {

        private final RestClient client;
        private final ServiceTokenProvider tokenProvider;

        public UserServiceClient(
                        @Value("${app.user-service.base-url}") String baseUrl,
                        ServiceTokenProvider tokenProvider) {
                this.tokenProvider = tokenProvider;

                var factory = new SimpleClientHttpRequestFactory();
                factory.setConnectTimeout(3000);
                factory.setReadTimeout(5000);

                this.client = RestClient.builder()
                                .baseUrl(Objects.requireNonNull(baseUrl))
                                .requestFactory(factory)
                                .build();
        }

        @Override
        public Optional<CustomerContact> findByCustomerId(
                        String customerId) {

                String accessToken = Objects.requireNonNull(
                                tokenProvider.getAccessToken());

                try {

                        CustomerResponse response = client.get()
                                        .uri("/api/users/customers/{id}", customerId)
                                        .headers(headers -> headers.setBearerAuth(accessToken))
                                        .retrieve()
                                        .body(CustomerResponse.class);

                        if (response == null || !customerId.equals(response.customerId())
                                        || response.contactEmail() == null
                                        || !response.contactEmail().matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
                                throw new IllegalStateException("User Service returned an invalid customer contact");
                        }

                        return Optional.of(new CustomerContact(
                                        response.customerId(),
                                        response.contactEmail(),
                                        response.locale()));

                } catch (HttpClientErrorException.NotFound exception) {
                        return Optional.empty();
                }
        }

        @JsonIgnoreProperties(ignoreUnknown = true)
        public record CustomerResponse(
                        String customerId,
                        String contactEmail,
                        String locale) {
        }
}