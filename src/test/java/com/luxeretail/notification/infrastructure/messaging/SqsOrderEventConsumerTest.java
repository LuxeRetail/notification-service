package com.luxeretail.notification.infrastructure.messaging;

import com.luxeretail.notification.application.service.DeliveryRetryException;
import com.luxeretail.notification.infrastructure.config.AwsProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.services.sesv2.model.SesV2Exception;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.GetQueueUrlResponse;
import software.amazon.awssdk.services.sqs.model.QueueDoesNotExistException;
import software.amazon.awssdk.services.sqs.model.SqsException;
import tools.jackson.databind.ObjectMapper;

import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SqsOrderEventConsumerTest {

    private static SqsOrderEventConsumer consumerFor(SqsClient sqsClient, AwsProperties properties) {
        return new SqsOrderEventConsumer(sqsClient, properties, new ObjectMapper(), null, null);
    }

    private static AwsProperties awsProperties(String endpoint) {
        return new AwsProperties("ap-southeast-2", "", endpoint,
                new AwsProperties.DynamoDb("", "prod_notification_deliveries"),
                new AwsProperties.Sqs("", "luxeretail-prod-order-events"));
    }

    @Test
    void failureDetailIncludesProviderCodeStatusAndRedactsEmail() {
        var error = SesV2Exception.builder()
                .statusCode(400)
                .awsErrorDetails(AwsErrorDetails.builder()
                        .errorCode("MessageRejected")
                        .errorMessage("Email address buyer@example.com is not verified")
                        .build())
                .build();

        String detail = SqsOrderEventConsumer.failureDetail(error);

        assertTrue(detail.contains("awsErrorCode=MessageRejected"), detail);
        assertTrue(detail.contains("httpStatus=400"), detail);
        assertTrue(detail.contains("<email>"), detail);
        assertFalse(detail.contains("buyer@example.com"), detail);
    }

    @Test
    void failureDetailFollowsCauseChainAndIncludesDependencyStatus() {
        var error = new DeliveryRetryException("Delivery failed; queue retry required", 60,
                new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Service authentication is unavailable"));

        String detail = SqsOrderEventConsumer.failureDetail(error);

        assertTrue(detail.contains("DeliveryRetryException"), detail);
        assertTrue(detail.contains(" <- "), detail);
        assertTrue(detail.contains("ResponseStatusException"), detail);
        assertTrue(detail.contains("503"), detail);
    }

    @Test
    void failureDetailIncludesRestClientErrorStatus() {
        var error = HttpClientErrorException.create(HttpStatus.FORBIDDEN, "Forbidden",
                HttpHeaders.EMPTY, new byte[0], null);

        String detail = SqsOrderEventConsumer.failureDetail(error);

        assertTrue(detail.contains("httpStatus=403"), detail);
        assertTrue(detail.contains("Forbidden"), detail);
    }

    @Test
    void failureDetailHandlesMissingProviderDetailsAndLongMessages() {
        var error = SesV2Exception.builder()
                .statusCode(500)
                .message("   " + "provider-error ".repeat(60))
                .build();

        String detail = SqsOrderEventConsumer.failureDetail(error);

        assertTrue(detail.contains("awsErrorCode=unknown"), detail);
        assertTrue(detail.contains("httpStatus=500"), detail);
        assertTrue(detail.endsWith("...)"), detail);
        assertTrue(detail.length() < 700, detail);
    }

    @Test
    void failureDetailOmitsMissingMessages() {
        assertTrue(SqsOrderEventConsumer.failureDetail(new RuntimeException()).contains("RuntimeException"));
        assertTrue(SqsOrderEventConsumer.failureDetail(new RuntimeException("   ")).contains("RuntimeException"));
    }

    @Test
    void announceConsumerReadyReportsRegionalEndpoint() {
        var consumer = consumerFor(null, awsProperties(""));

        assertDoesNotThrow(consumer::announceConsumerReady);
    }

    @Test
    void announceConsumerReadyReportsConfiguredEndpoint() {
        var consumer = consumerFor(null, awsProperties("http://localhost:4566"));

        assertDoesNotThrow(consumer::announceConsumerReady);
    }

    @Test
    @SuppressWarnings("unchecked")
    void pollReportsQueueFailureWithoutThrowing() {
        var sqsClient = mock(SqsClient.class);
        when(sqsClient.getQueueUrl(any(Consumer.class)))
                .thenReturn(GetQueueUrlResponse.builder().queueUrl("http://queue").build());
        when(sqsClient.receiveMessage(any(Consumer.class)))
                .thenThrow(SqsException.builder()
                        .statusCode(500)
                        .awsErrorDetails(AwsErrorDetails.builder()
                                .errorCode("InternalError")
                                .errorMessage("queue unavailable")
                                .build())
                        .build());

        var consumer = consumerFor(sqsClient, awsProperties(""));

        assertDoesNotThrow(consumer::poll);
    }

    @Test
    @SuppressWarnings("unchecked")
    void pollWaitsWhenQueueDoesNotExistYet() {
        var sqsClient = mock(SqsClient.class);
        when(sqsClient.getQueueUrl(any(Consumer.class)))
                .thenThrow(QueueDoesNotExistException.builder().message("missing").build());

        var consumer = consumerFor(sqsClient, awsProperties(""));

        assertDoesNotThrow(consumer::poll);
    }
}
