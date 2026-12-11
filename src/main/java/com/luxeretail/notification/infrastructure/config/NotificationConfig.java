package com.luxeretail.notification.infrastructure.config;

import com.luxeretail.notification.application.service.NotificationService;
import com.luxeretail.notification.application.port.outbound.NotificationRepository;
import com.luxeretail.notification.application.port.outbound.NotificationSender;
import com.luxeretail.notification.application.port.outbound.CustomerContactPort;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class NotificationConfig {

    @Bean
    public NotificationService notificationService(
            NotificationRepository repository,
            NotificationSender sender,
            CustomerContactPort customerContactPort
    ) {
        return new NotificationService(
                repository,
                sender,
                customerContactPort
        );
    }
}