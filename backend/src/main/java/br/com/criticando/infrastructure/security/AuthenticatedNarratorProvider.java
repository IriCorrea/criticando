package br.com.criticando.infrastructure.security;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public class AuthenticatedNarratorProvider {

    public String getCurrentNarratorEmail() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw new AccessDeniedException("Narrador não autenticado.");
        }

        Object principal = authentication.getPrincipal();
        if (principal instanceof Jwt jwt) {
            String email = jwt.getClaimAsString("email");
            if (email != null && !email.isBlank()) {
                return email.trim();
            }
            String subject = jwt.getSubject();
            if (subject != null && subject.contains("@")) {
                return subject.trim();
            }
            throw new AccessDeniedException("O token JWT não contém o claim 'email' do narrador.");
        }

        String name = authentication.getName();
        if (name != null && !name.isBlank()) {
            return name.trim();
        }

        throw new AccessDeniedException("Não foi possível identificar o e-mail do narrador autenticado.");
    }
}
