package com.luxeretail.notification.infrastructure.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sesv2.SesV2Client;

@Configuration
@Profile("prod")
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