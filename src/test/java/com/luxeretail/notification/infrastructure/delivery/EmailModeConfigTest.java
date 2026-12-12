package com.luxeretail.notification.infrastructure.delivery;

import com.luxeretail.notification.application.port.outbound.NotificationSender;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import software.amazon.awssdk.services.sesv2.SesV2Client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class EmailModeConfigTest {

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner()
                    .withInitializer(context ->
                            context.getEnvironment()
                                    .setActiveProfiles("prod"))
                    .withUserConfiguration(
                            HostedMockNotificationSender.class,
                            SesNotificationSender.class)
                    .withBean(SesV2Client.class,
                            () -> mock(SesV2Client.class))
                    .withPropertyValues(
                            "app.notification.from-email=test@example.com");

    @Test
    void shouldSelectHostedMockSender() {

        runner.withPropertyValues(
                "app.notification.email-mode=mock")
                .run(context -> {

                    assertThat(context)
                            .hasSingleBean(NotificationSender.class)
                            .hasSingleBean(HostedMockNotificationSender.class)
                            .doesNotHaveBean(SesNotificationSender.class);
                });
    }

    @Test
    void shouldSelectSesSender() {

        runner.withPropertyValues(
                "app.notification.email-mode=ses")
                .run(context -> {

                    assertThat(context)
                            .hasSingleBean(NotificationSender.class)
                            .hasSingleBean(SesNotificationSender.class)
                            .doesNotHaveBean(HostedMockNotificationSender.class);
                });
    }

    @Test
    void shouldUseSesByDefault() {

        runner.run(context -> {

            assertThat(context)
                    .hasSingleBean(NotificationSender.class)
                    .hasSingleBean(SesNotificationSender.class)
                    .doesNotHaveBean(HostedMockNotificationSender.class);
        });
    }
}