package com.techzone.engagement.infrastructure.security;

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
                        .requestMatchers(HttpMethod.GET,
                                "/api/engagement/v1/warranty/lookup",
                                "/api/warranty/lookup").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/engagement/v1/products/*/reviews",
                                "/api/engagement/v1/products/*/reviews/summary",
                                "/api/products/*/reviews",
                                "/api/products/*/reviews/summary").permitAll()
                        .requestMatchers(HttpMethod.POST,
                                "/api/engagement/v1/reviews",
                                "/api/engagement/v1/reviews/*/like",
                                "/api/reviews",
                                "/api/reviews/*/like").permitAll()
                        .requestMatchers(
                                "/api/engagement/v1/warranty/admin/**",
                                "/api/warranty/admin/**").hasRole("ADMIN")
                        .requestMatchers(
                                "/api/engagement/v1/notifications/admin/**",
                                "/api/notifications/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/engagement/v1/notifications/**").authenticated()
                        .requestMatchers("/api/notifications/**").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/engagement/v1/reviews/my-reviews").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/reviews/my-reviews").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/engagement/v1/reviews/**", "/api/reviews/**").permitAll()
                        .requestMatchers("/api/engagement/v1/warranty/my-warranties").authenticated()
                        .requestMatchers("/api/engagement/v1/warranty/claims").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/warranty/my-warranties").hasAuthority("SCOPE_external")
                        .requestMatchers(HttpMethod.POST, "/api/warranty/claims").hasAuthority("SCOPE_external")
                        .requestMatchers("/api/engagement/v1/wishlist/**").authenticated()
                        .requestMatchers("/api/wishlist/**", "/api/wishlist").hasAuthority("SCOPE_external")
                        .anyRequest().denyAll()
                )
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
                );

        return http.build();
    }
}
