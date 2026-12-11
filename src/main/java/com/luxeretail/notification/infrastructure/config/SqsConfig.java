package com.luxeretail.notification.infrastructure.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;

import java.net.URI;
import java.time.Duration;

@Configuration
@EnableScheduling
public class SqsConfig {

    @Bean
    public SqsClient sqsClient(AwsProperties properties) {

        var builder = SqsClient.builder()
                .region(Region.of(properties.region()))
                .overrideConfiguration(config -> config
                        .apiCallTimeout(Duration.ofSeconds(35))
                        .apiCallAttemptTimeout(Duration.ofSeconds(25)));

        String endpoint = properties.sqs().endpoint();

        if (endpoint != null && !endpoint.isBlank()) {

            builder.endpointOverride(URI.create(endpoint));

            builder.credentialsProvider(
                    StaticCredentialsProvider.create(
                            AwsBasicCredentials.create(
                                    properties.accessKey(),
                                    properties.secretKey()
                            )
                    )
            );

        } else {

            builder.credentialsProvider(
                    DefaultCredentialsProvider.create()
            );
        }

        return builder.build();
    }
}