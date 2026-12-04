package br.com.criticando.infrastructure.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Objects;

public class WebhookApiKeyAuthenticationFilter extends OncePerRequestFilter {

    public static final String OPENAPI_WEBHOOK_KEY_HEADER = "X-Webhook-Key";
    public static final String ALT_WEBHOOK_KEY_HEADER = "X-Webhook-Api-Key";
    public static final String WEBHOOK_AUTHORITY = "ROLE_WEBHOOK";

    private final String expectedApiKey;
    private final RestSecurityErrorHandler errorHandler;

    public WebhookApiKeyAuthenticationFilter(String expectedApiKey, RestSecurityErrorHandler errorHandler) {
        this.expectedApiKey = expectedApiKey == null ? "" : expectedApiKey.trim();
        this.errorHandler = Objects.requireNonNull(errorHandler, "errorHandler é obrigatório.");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String providedKey = resolveHeader(request);
        if (expectedApiKey.isEmpty() || providedKey == null || providedKey.isBlank()) {
            SecurityContextHolder.clearContext();
            errorHandler.writeUnauthorized(
                    request,
                    response,
                    "WEBHOOK_API_KEY_MISSING",
                    "Header de autenticação do webhook ausente."
            );
            return;
        }

        boolean matches = MessageDigest.isEqual(
                providedKey.trim().getBytes(StandardCharsets.UTF_8),
                expectedApiKey.getBytes(StandardCharsets.UTF_8)
        );
        if (!matches) {
            SecurityContextHolder.clearContext();
            errorHandler.writeUnauthorized(
                    request,
                    response,
                    "WEBHOOK_API_KEY_INVALID",
                    "Chave de autenticação do webhook inválida."
            );
            return;
        }

        PreAuthenticatedAuthenticationToken authentication = new PreAuthenticatedAuthenticationToken(
                "whatsapp-gateway",
                null,
                List.of(new SimpleGrantedAuthority(WEBHOOK_AUTHORITY))
        );
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);

        filterChain.doFilter(request, response);
    }

    private static String resolveHeader(HttpServletRequest request) {
        String primary = request.getHeader(OPENAPI_WEBHOOK_KEY_HEADER);
        if (primary != null && !primary.isBlank()) {
            return primary;
        }
        return request.getHeader(ALT_WEBHOOK_KEY_HEADER);
    }
}
