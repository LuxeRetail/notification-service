package com.luxeretail.notification.presentation.rest;

import com.luxeretail.notification.application.port.inbound.NotificationQueryUseCase;
import com.luxeretail.notification.domain.*;
import com.luxeretail.notification.security.SecurityConfig;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.*;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.springframework.security.core.authority.SimpleGrantedAuthority;

@WebMvcTest(NotificationController.class)
@Import(SecurityConfig.class)
@ActiveProfiles("local")
class NotificationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private NotificationQueryUseCase queryUseCase;

    private static final String ENDPOINT =
            "/api/notifications/events/event-001";

    @Test
    void shouldRejectUnauthenticatedRequest() throws Exception {

        mockMvc.perform(get(ENDPOINT))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(queryUseCase);
    }

    @Test
    void shouldRejectCustomerAccess() throws Exception {

        mockMvc.perform(get(ENDPOINT)
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority(
                                        "ROLE_CUSTOMER"
                                ))))
                .andExpect(status().isForbidden());

        verifyNoInteractions(queryUseCase);
    }

    @Test
    void shouldReturnNotFoundForMissingEvent() throws Exception {

        when(queryUseCase.findByEventId("event-001"))
                .thenReturn(List.of());

        mockMvc.perform(get(ENDPOINT)
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority(
                                        "ROLE_ADMIN"
                                ))))
                .andExpect(status().isNotFound());
    }

    @Test
    void shouldReturnDeliveryForAdmin() throws Exception {

        when(queryUseCase.findByEventId("event-001"))
                .thenReturn(List.of(createDelivery()));

        mockMvc.perform(get(ENDPOINT)
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority(
                                        "ROLE_ADMIN"
                                ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].eventId")
                        .value("event-001"))
                .andExpect(jsonPath("$[0].status")
                        .value("SENT"))
                .andExpect(jsonPath("$[0].attemptCount")
                        .value(1));
    }

    @Test
    void shouldAllowStaffAccess() throws Exception {

        when(queryUseCase.findByEventId("event-001"))
                .thenReturn(List.of(createDelivery()));

        mockMvc.perform(get(ENDPOINT)
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority(
                                        "ROLE_STAFF"
                                ))))
                .andExpect(status().isOk());
    }

    @Test
    void shouldListDeliveriesForStaff() throws Exception {

        when(queryUseCase.findRecent())
                .thenReturn(List.of(createDelivery()));

        mockMvc.perform(get("/api/notifications")
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority(
                                        "ROLE_STAFF"
                                ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].eventId")
                        .value("event-001"));
    }

    @Test
    void shouldNotListDeliveriesForCustomers() throws Exception {

        mockMvc.perform(get("/api/notifications")
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority(
                                        "ROLE_CUSTOMER"
                                ))))
                .andExpect(status().isForbidden());

        verifyNoInteractions(queryUseCase);
    }

    private NotificationDelivery createDelivery() {

        return new NotificationDelivery(
                "event-001",
                "EMAIL#customer-001",
                "order-001",
                "customer-001",
                NotificationChannel.EMAIL,
                "ORDER_CREATED",
                "en",
                DeliveryStatus.SENT,
                1,
                "LOCAL-001",
                null,
                null,
                Instant.now()
        );
    }
}