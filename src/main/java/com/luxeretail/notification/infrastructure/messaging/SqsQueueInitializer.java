package com.luxeretail.notification.infrastructure.messaging;

import com.luxeretail.notification.infrastructure.config.AwsProperties;

import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;
import software.amazon.awssdk.services.sqs.model.QueueDoesNotExistException;

import java.util.Map;

@Component
@Profile("local")
@ConditionalOnProperty(
        name = "app.notification.consumer-enabled",
        havingValue = "true"
)
public class SqsQueueInitializer implements ApplicationRunner {

    private final SqsClient sqsClient;
    private final AwsProperties properties;

    public SqsQueueInitializer(
            SqsClient sqsClient,
            AwsProperties properties
    ) {
        this.sqsClient = sqsClient;
        this.properties = properties;
    }

    @Override
    public void run(
            org.springframework.boot.ApplicationArguments args
    ) {

        String queueName = properties.sqs().queueName();

        String dlqUrl = getOrCreateQueue(queueName + "-dlq");

        String dlqArn = sqsClient.getQueueAttributes(request ->
                request.queueUrl(dlqUrl)
                        .attributeNames(QueueAttributeName.QUEUE_ARN))
                .attributes()
                .get(QueueAttributeName.QUEUE_ARN);

        String queueUrl = getOrCreateQueue(queueName);

        String redrivePolicy = """
                {
                  "deadLetterTargetArn": "%s",
                  "maxReceiveCount": "5"
                }
                """.formatted(dlqArn);

        sqsClient.setQueueAttributes(request ->
                request.queueUrl(queueUrl)
                        .attributes(Map.of(
                                QueueAttributeName.REDRIVE_POLICY,
                                redrivePolicy,
                                QueueAttributeName.VISIBILITY_TIMEOUT, "180",
                                QueueAttributeName.MESSAGE_RETENTION_PERIOD, "345600"
                        )));
    }

    private String getOrCreateQueue(String name) {

        try {

            return sqsClient.getQueueUrl(request ->
                    request.queueName(name)).queueUrl();

        } catch (QueueDoesNotExistException exception) {

            return sqsClient.createQueue(request ->
                    request.queueName(name)).queueUrl();
        }
    }
}
