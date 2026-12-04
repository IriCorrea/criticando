package br.com.criticando.domain.model;

import br.com.criticando.domain.exception.DomainException;
import br.com.criticando.domain.exception.UnauthorizedCampaignAccessException;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

public record Campaign(
        String id,
        String narratorEmail,
        String name,
        CampaignSlug publicSlug,
        String whatsappTarget,
        Instant createdAt
) {

    private static final int MAX_NAME_LENGTH = 120;
    private static final int MIN_TARGET_LENGTH = 3;
    private static final int MAX_TARGET_LENGTH = 120;

    public Campaign {
        id = requireNonBlank(id, "O identificador da campanha é obrigatório.");
        narratorEmail = normalizeEmail(narratorEmail);
        name = requireNonBlank(name, "O nome da campanha é obrigatório.");
        if (name.length() > MAX_NAME_LENGTH) {
            throw new DomainException(
                    "O nome da campanha deve ter no máximo %d caracteres.".formatted(MAX_NAME_LENGTH)
            );
        }
        if (publicSlug == null) {
            throw new DomainException("O slug público da campanha é obrigatório.");
        }
        whatsappTarget = requireNonBlank(whatsappTarget, "O destino do WhatsApp da campanha é obrigatório.");
        if (whatsappTarget.length() < MIN_TARGET_LENGTH || whatsappTarget.length() > MAX_TARGET_LENGTH) {
            throw new DomainException(
                    "O destino do WhatsApp deve ter entre %d e %d caracteres."
                            .formatted(MIN_TARGET_LENGTH, MAX_TARGET_LENGTH)
            );
        }
        if (createdAt == null) {
            throw new DomainException("A data de criação da campanha é obrigatória.");
        }
    }

    public static Campaign create(String narratorEmail, String name, String whatsappTarget) {
        return create(narratorEmail, name, whatsappTarget, Instant.now());
    }

    public static Campaign create(String narratorEmail, String name, String whatsappTarget, Instant createdAt) {
        return new Campaign(
                UUID.randomUUID().toString(),
                narratorEmail,
                name,
                CampaignSlug.generate(name),
                whatsappTarget,
                createdAt
        );
    }

    public static Campaign restore(
            String id,
            String narratorEmail,
            String name,
            CampaignSlug publicSlug,
            String whatsappTarget,
            Instant createdAt
    ) {
        return new Campaign(id, narratorEmail, name, publicSlug, whatsappTarget, createdAt);
    }

    public boolean isOwnedBy(String requesterEmail) {
        if (requesterEmail == null || requesterEmail.isBlank()) {
            return false;
        }
        return this.narratorEmail.equalsIgnoreCase(requesterEmail.trim());
    }

    public void assertOwnedBy(String requesterEmail) {
        if (!isOwnedBy(requesterEmail)) {
            String safeRequester = requesterEmail == null ? "<anônimo>" : requesterEmail.trim();
            throw new UnauthorizedCampaignAccessException(this.id, safeRequester);
        }
    }

    public static String normalizeEmail(String rawEmail) {
        String trimmed = requireNonBlank(rawEmail, "O e-mail do narrador é obrigatório.");
        if (!trimmed.contains("@") || trimmed.startsWith("@") || trimmed.endsWith("@")) {
            throw new DomainException("Formato de e-mail inválido: '%s'.".formatted(trimmed));
        }
        return trimmed.toLowerCase(Locale.ROOT);
    }

    private static String requireNonBlank(String value, String errorMessage) {
        if (value == null || value.trim().isEmpty()) {
            throw new DomainException(errorMessage);
        }
        return value.trim();
    }
}
