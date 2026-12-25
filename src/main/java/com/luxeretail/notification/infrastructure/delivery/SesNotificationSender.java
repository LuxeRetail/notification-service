package com.luxeretail.notification.infrastructure.delivery;

import com.luxeretail.notification.application.port.outbound.NotificationSender;
import com.luxeretail.notification.domain.NotificationChannel;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import software.amazon.awssdk.services.sesv2.SesV2Client;
import software.amazon.awssdk.services.sesv2.model.*;

@Component
@Profile("prod")
public class SesNotificationSender implements NotificationSender {

    private static final Logger log =
            LoggerFactory.getLogger(SesNotificationSender.class);

    private final SesV2Client sesClient;
    private final String fromEmail;

    public SesNotificationSender(
            SesV2Client sesClient,
            @Value("${app.notification.from-email}") String fromEmail
    ) {
        this.sesClient = sesClient;
        this.fromEmail = fromEmail;
    }

    @Override
    public String send(
            NotificationChannel channel,
            String recipient,
            String subject,
            String message
    ) {

        if (channel != NotificationChannel.EMAIL) {
            throw new IllegalArgumentException(
                    "Unsupported notification channel"
            );
        }

        SendEmailRequest request = SendEmailRequest.builder()

                .fromEmailAddress(fromEmail)

                .destination(Destination.builder()
                        .toAddresses(recipient)
                        .build())

                .content(EmailContent.builder()
                        .simple(Message.builder()

                                .subject(Content.builder()
                                        .data(subject)
                                        .charset("UTF-8")
                                        .build())

                                .body(Body.builder()
                                        .text(Content.builder()
                                                .data(message)
                                                .charset("UTF-8")
                                                .build())
                                        .build())

                                .build())
                        .build())

                .build();

        String messageId = sesClient.sendEmail(request).messageId();
        log.info("SES accepted email: messageId={}, subject={}", messageId, subject);
        return messageId;
    }
}