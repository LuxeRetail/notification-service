package com.luxeretail.notification.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.aws")
public record AwsProperties(
        String region,
        String accessKey,
        String secretKey,
        DynamoDb dynamodb,
        Sqs sqs
) {

    public record DynamoDb(
            String endpoint,
            String tableName
    ) {
    }

    public record Sqs(
            String endpoint,
            String queueName
    ) {
    }
}
