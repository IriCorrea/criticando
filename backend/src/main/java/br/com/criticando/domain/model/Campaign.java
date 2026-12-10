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
    private static final java.util.regex.Pattern PURE_INVITE_CODE_PATTERN =
            java.util.regex.Pattern.compile("^[A-Za-z0-9_-]{10,64}$");
    private static final java.util.regex.Pattern CONTAINS_LETTER_PATTERN =
            java.util.regex.Pattern.compile(".*[A-Za-z].*");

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
        assertPersistableWhatsappTarget(whatsappTarget);
        return new Campaign(
                UUID.randomUUID().toString(),
                narratorEmail,
                name,
                CampaignSlug.generate(name),
                whatsappTarget,
                createdAt
        );
    }

    private static void assertPersistableWhatsappTarget(String rawTarget) {
        if (rawTarget == null || rawTarget.isBlank()) {
            return;
        }
        String trimmed = rawTarget.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://")
                || lower.startsWith("https://")
                || lower.contains("chat.whatsapp.com")
                || lower.contains("://")
                || trimmed.contains("/")) {
            throw new DomainException(
                    "Não é permitido salvar o link de convite cru na campanha. Resolva o convite para um JID de grupo (@g.us) válido antes de salvar."
            );
        }
        if (!trimmed.contains("@")
                && PURE_INVITE_CODE_PATTERN.matcher(trimmed).matches()
                && CONTAINS_LETTER_PATTERN.matcher(trimmed).matches()) {
            throw new DomainException(
                    "Não é permitido salvar o código de convite sem resolução na campanha. Resolva o convite para um JID de grupo (@g.us) válido antes de salvar."
            );
        }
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

    public Campaign withUpdates(String newName, String newWhatsappTarget) {
        assertPersistableWhatsappTarget(newWhatsappTarget);
        return new Campaign(
                this.id,
                this.narratorEmail,
                newName,
                this.publicSlug,
                newWhatsappTarget,
                this.createdAt
        );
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
