package com.techzone.orders.infrastructure.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

@Configuration
@EnableWebSecurity
public class SecurityConfiguration {

    @Bean
    public JwtDecoder jwtDecoder(
            @Value("${JWT_SECRET}") String secret,
            @Value("${JWT_ISSUER:techzone-computer}") String issuer
    ) {
        SecretKey key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(issuer));
        return decoder;
    }

    @Bean
    public JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName("role");
        authorities.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            var granted = new ArrayList<>(authorities.convert(jwt));
            String scope = jwt.getClaimAsString("scope");
            if (scope != null && !scope.isBlank()) {
                granted.add(new org.springframework.security.core.authority.SimpleGrantedAuthority(
                        "SCOPE_" + scope));
            }
            return granted;
        });
        return converter;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> {
                })
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health/**").permitAll()
                        .requestMatchers("/actuator/prometheus").permitAll()
                        .requestMatchers("/error").permitAll()
                        .requestMatchers("/api/orders/v1/internal/**").permitAll()
                        .requestMatchers(HttpMethod.POST,
                                "/api/orders/v1/orders",
                                "/api/orders").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/orders/v1/orders/my-orders",
                                "/api/orders/my-orders").authenticated()
                        .requestMatchers(HttpMethod.GET,
                                "/api/orders/v1/orders/{id}",
                                "/api/orders/{id}").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/orders/v1/orders",
                                "/api/orders").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PATCH,
                                "/api/orders/v1/orders/**",
                                "/api/orders/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE,
                                "/api/orders/v1/orders/**",
                                "/api/orders/**").hasRole("ADMIN")
                        .anyRequest().denyAll()
                )
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
                );

        return http.build();
    }
}
