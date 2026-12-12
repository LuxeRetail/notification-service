package com.luxeretail.notification.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.GrantedAuthority;

import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;

import javax.crypto.spec.SecretKeySpec;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

@Configuration
public class SecurityConfig {

        @Bean
        public SecurityFilterChain securityFilterChain(
                        HttpSecurity http) throws Exception {

                return http
                                .csrf(csrf -> csrf.disable())

                                .sessionManagement(session -> session.sessionCreationPolicy(
                                                SessionCreationPolicy.STATELESS))

                                .authorizeHttpRequests(auth -> auth

                                                .requestMatchers(
                                                                "/actuator/health",
                                                                "/actuator/health/**")
                                                .permitAll()

                                                .requestMatchers(
                                                                "/api/notifications/**")
                                                .hasAnyRole("ADMIN", "STAFF")

                                                .anyRequest().denyAll())

                                .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(
                                                jwtAuthenticationConverter())))

                                .build();
        }

        @Bean
        @Profile("local")
        public JwtDecoder localJwtDecoder(
                        @Value("${app.security.local-jwt.secret}") String secret) {

                var key = new SecretKeySpec(
                                secret.getBytes(StandardCharsets.UTF_8),
                                "HmacSHA256");

                return NimbusJwtDecoder
                                .withSecretKey(key)
                                .macAlgorithm(MacAlgorithm.HS256)
                                .build();
        }

        @Bean
        @Profile("prod")
        public JwtDecoder productionJwtDecoder(
                        @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer,

                        @Value("${app.security.cognito.client-id}") String clientId) {

                NimbusJwtDecoder decoder = NimbusJwtDecoder
                                .withJwkSetUri(issuer + "/.well-known/jwks.json")
                                .jwsAlgorithm(SignatureAlgorithm.RS256)
                                .build();

                decoder.setJwtValidator(
                                productionJwtValidator(issuer, clientId));

                return decoder;
        }

        static OAuth2TokenValidator<Jwt> productionJwtValidator(
                        String issuer,
                        String clientId) {

                return new DelegatingOAuth2TokenValidator<>(
                                JwtValidators.createDefaultWithIssuer(issuer),

                                new JwtClaimValidator<String>(
                                                "token_use", "access"::equals),

                                new JwtClaimValidator<String>(
                                                "client_id", clientId::equals));
        }

        @Bean
        public JwtAuthenticationConverter jwtAuthenticationConverter() {

                JwtAuthenticationConverter converter = new JwtAuthenticationConverter();

                converter.setJwtGrantedAuthoritiesConverter(jwt -> {

                        Set<GrantedAuthority> authorities = new HashSet<>();

                        addRoles(authorities, jwt.getClaims().get("roles"));

                        addRoles(authorities,
                                        jwt.getClaims().get("cognito:groups"));

                        return authorities;
                });

                return converter;
        }

        private void addRoles(
                        Set<GrantedAuthority> authorities,
                        Object claim) {

                if (claim instanceof Collection<?> roles) {

                        for (Object role : roles) {

                                if (role != null && !role.toString().isBlank()) {

                                        String name = role.toString()
                                                        .trim()
                                                        .toUpperCase(java.util.Locale.ROOT);

                                        if (!name.startsWith("ROLE_")) {
                                                name = "ROLE_" + name;
                                        }

                                        authorities.add(
                                                        new SimpleGrantedAuthority(name));
                                }
                        }
                }
        }
}