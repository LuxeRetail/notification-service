package com.luxeretail.notification.infrastructure.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sesv2.SesV2Client;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@Configuration
@Profile("prod")
@ConditionalOnProperty(
        name = "app.notification.email-mode",
        havingValue = "ses",
        matchIfMissing = true
)
public class SesConfig {

    @Bean
    public SesV2Client sesClient(AwsProperties properties) {

        return SesV2Client.builder()
                .region(Region.of(properties.region()))
                .credentialsProvider(
                        DefaultCredentialsProvider.create()
                )
                .build();
    }
}