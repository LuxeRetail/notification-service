package com.luxeretail.notification.infrastructure.persistence.dynamodb;

import com.luxeretail.notification.infrastructure.config.AwsProperties;

import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.*;

@Component
@Profile("local")
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "app.dynamodb.auto-create-tables", havingValue = "true")
public class DynamoDbInitializer implements CommandLineRunner {

    private static final Logger log =
            LoggerFactory.getLogger(DynamoDbInitializer.class);

    private final DynamoDbClient dynamoDb;
    private final AwsProperties properties;

    public DynamoDbInitializer(
            DynamoDbClient dynamoDb,
            AwsProperties properties
    ) {
        this.dynamoDb = dynamoDb;
        this.properties = properties;
    }

    @Override
    public void run(String... args) {

        String tableName = properties.dynamodb().tableName();

        try {

            dynamoDb.describeTable(request ->
                    request.tableName(tableName));

        } catch (ResourceNotFoundException exception) {

            try {

                dynamoDb.createTable(CreateTableRequest.builder()
                        .tableName(tableName)

                        .attributeDefinitions(
                                AttributeDefinition.builder()
                                        .attributeName("event_id")
                                        .attributeType(ScalarAttributeType.S)
                                        .build(),

                                AttributeDefinition.builder()
                                        .attributeName("channel_recipient_key")
                                        .attributeType(ScalarAttributeType.S)
                                        .build()
                        )

                        .keySchema(
                                KeySchemaElement.builder()
                                        .attributeName("event_id")
                                        .keyType(KeyType.HASH)
                                        .build(),

                                KeySchemaElement.builder()
                                        .attributeName("channel_recipient_key")
                                        .keyType(KeyType.RANGE)
                                        .build()
                        )

                        .billingMode(BillingMode.PAY_PER_REQUEST)
                        .build());

                log.info("Created DynamoDB table: {}", tableName);

            } catch (ResourceInUseException ignored) {
                log.info("Table creation already started: {}", tableName);
            }
        }

        try (var waiter = dynamoDb.waiter()) {
            waiter.waitUntilTableExists(request ->
                    request.tableName(tableName));
        }

        log.info("DynamoDB table ready: {}", tableName);
    }
}
