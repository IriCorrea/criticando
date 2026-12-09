package br.com.criticando.infrastructure.config;

import br.com.criticando.infrastructure.security.RestSecurityErrorHandler;
import br.com.criticando.infrastructure.security.WebhookApiKeyAuthenticationFilter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String GOOGLE_ALT_ISSUER = "accounts.google.com";
    private static final String GOOGLE_HTTPS_ISSUER = "https://accounts.google.com";

    @Bean
    @Order(1)
    public SecurityFilterChain webhookSecurityFilterChain(
            HttpSecurity http,
            CriticandoProperties properties,
            RestSecurityErrorHandler errorHandler
    ) throws Exception {
        String webhookKey = properties.security() != null ? properties.security().webhookApiKey() : "";
        WebhookApiKeyAuthenticationFilter apiKeyFilter = new WebhookApiKeyAuthenticationFilter(webhookKey, errorHandler);

        return http
                .securityMatcher("/api/webhooks/whatsapp", "/api/webhooks/**")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(errorHandler)
                        .accessDeniedHandler(errorHandler)
                )
                .addFilterBefore(apiKeyFilter, UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, "/api/webhooks/whatsapp").hasAuthority(WebhookApiKeyAuthenticationFilter.WEBHOOK_AUTHORITY)
                        .anyRequest().denyAll()
                )
                .build();
    }

    @Bean
    @Order(2)
    public SecurityFilterChain publicSecurityFilterChain(HttpSecurity http) throws Exception {
        return http
                .securityMatcher("/api/public/**")
                .cors(Customizer.withDefaults())
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/api/public/**").permitAll()
                )
                .build();
    }

    @Bean
    @Order(3)
    public SecurityFilterChain adminSecurityFilterChain(
            HttpSecurity http,
            @Qualifier("googleJwtDecoder") JwtDecoder jwtDecoder,
            RestSecurityErrorHandler errorHandler
    ) throws Exception {
        return http
                .cors(Customizer.withDefaults())
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(errorHandler)
                        .accessDeniedHandler(errorHandler)
                )
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/api/admin/**").authenticated()
                        .anyRequest().denyAll()
                )
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.decoder(jwtDecoder))
                        .authenticationEntryPoint(errorHandler)
                        .accessDeniedHandler(errorHandler)
                )
                .build();
    }

    @Bean("googleJwtDecoder")
    @ConditionalOnMissingBean(name = "googleJwtDecoder")
    public JwtDecoder googleJwtDecoder(CriticandoProperties properties) {
        String jwkSetUri = properties.security().googleJwkSetUri();
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri).build();
        decoder.setJwtValidator(buildGoogleTokenValidator(properties));
        return decoder;
    }

    public static OAuth2TokenValidator<Jwt> buildGoogleTokenValidator(CriticandoProperties properties) {
        String expectedClientId = properties.security().googleClientId();
        String configuredIssuer = properties.security().googleIssuerUri();

        Set<String> acceptedIssuers = new LinkedHashSet<>();
        if (configuredIssuer != null && !configuredIssuer.isBlank()) {
            acceptedIssuers.add(configuredIssuer.trim());
            if (GOOGLE_HTTPS_ISSUER.equals(configuredIssuer.trim())) {
                acceptedIssuers.add(GOOGLE_ALT_ISSUER);
            }
        }

        OAuth2TokenValidator<Jwt> issuerValidator = jwt -> {
            String iss = jwt.getClaimAsString("iss");
            if (iss != null && acceptedIssuers.contains(iss)) {
                return OAuth2TokenValidatorResult.success();
            }
            return OAuth2TokenValidatorResult.failure(
                    new OAuth2Error("invalid_token", "Issuer do token JWT inválido.", null)
            );
        };

        OAuth2TokenValidator<Jwt> audienceValidator = new JwtClaimValidator<List<String>>(
                "aud",
                aud -> expectedClientId != null
                        && !expectedClientId.isBlank()
                        && aud != null
                        && aud.contains(expectedClientId.trim())
        );

        OAuth2TokenValidator<Jwt> emailValidator = jwt -> {
            String email = jwt.getClaimAsString("email");
            if (email == null || email.isBlank()) {
                return OAuth2TokenValidatorResult.failure(
                        new OAuth2Error("invalid_token", "Claim 'email' obrigatório no Google ID Token.", null)
                );
            }
            Boolean emailVerified = jwt.getClaimAsBoolean("email_verified");
            if (emailVerified != null && !emailVerified) {
                return OAuth2TokenValidatorResult.failure(
                        new OAuth2Error("invalid_token", "O e-mail da conta Google não está verificado.", null)
                );
            }
            return OAuth2TokenValidatorResult.success();
        };

        return new DelegatingOAuth2TokenValidator<>(
                new JwtTimestampValidator(),
                issuerValidator,
                audienceValidator,
                emailValidator
        );
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(CriticandoProperties properties) {
        CorsConfiguration configuration = new CorsConfiguration();
        List<String> origins = properties.security() != null && properties.security().corsAllowedOrigins() != null
                ? properties.security().corsAllowedOrigins().stream()
                        .filter(origin -> origin != null && !origin.isBlank())
                        .map(origin -> origin.trim().replaceAll("/+$", ""))
                        .distinct()
                        .toList()
                : List.of();
        configuration.setAllowedOrigins(origins);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept", "X-Webhook-Key", "X-Webhook-Api-Key"));
        configuration.setAllowCredentials(false);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
