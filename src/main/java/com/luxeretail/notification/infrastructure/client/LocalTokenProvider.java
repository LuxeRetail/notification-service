package com.luxeretail.notification.infrastructure.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("local")
public class LocalTokenProvider implements ServiceTokenProvider {

    private final String token;

    public LocalTokenProvider(
            @Value("${app.user-service.token:}") String token
    ) {
        this.token = token;
    }

    @Override
    public String getAccessToken() {

        if (token.isBlank()) {
            throw new IllegalStateException(
                    "User Service token is not configured"
            );
        }

        return token;
    }
}