package br.com.criticando.domain.model;

import br.com.criticando.domain.exception.DomainException;

import java.util.Locale;
import java.util.UUID;

public record Achievement(
        String id,
        String scope,
        String title,
        String description,
        String originalImageUrl,
        String stickerWebpUrl,
        String createdBy
) {

    public static final String GLOBAL_SCOPE = "GLOBAL";
    public static final String SYSTEM_CREATOR = "SYSTEM";
    public static final String CAMPAIGN_SCOPE_PREFIX = "campaign:";

    private static final int MAX_TITLE_LENGTH = 120;
    private static final int MAX_DESCRIPTION_LENGTH = 500;

    public Achievement {
        id = requireNonBlank(id, "O identificador da conquista é obrigatório.");
        scope = validateScope(scope);
        title = requireNonBlank(title, "O título da conquista é obrigatório.");
        if (title.length() > MAX_TITLE_LENGTH) {
            throw new DomainException(
                    "O título da conquista deve ter no máximo %d caracteres.".formatted(MAX_TITLE_LENGTH)
            );
        }
        description = requireNonBlank(description, "A descrição da conquista é obrigatória.");
        if (description.length() > MAX_DESCRIPTION_LENGTH) {
            throw new DomainException(
                    "A descrição da conquista deve ter no máximo %d caracteres.".formatted(MAX_DESCRIPTION_LENGTH)
            );
        }
        originalImageUrl = requireNonBlank(originalImageUrl, "A URL da imagem original é obrigatória.");
        stickerWebpUrl = requireNonBlank(stickerWebpUrl, "A URL da figurinha WebP é obrigatória.");
        createdBy = requireNonBlank(createdBy, "O autor da conquista é obrigatório.");
    }

    public static String campaignScope(String campaignId) {
        String cleanCampaignId = requireNonBlank(campaignId, "O identificador da campanha é obrigatório para o escopo.");
        return CAMPAIGN_SCOPE_PREFIX + cleanCampaignId;
    }

    public static Achievement createGlobal(
            String title,
            String description,
            String originalImageUrl,
            String stickerWebpUrl
    ) {
        return new Achievement(
                UUID.randomUUID().toString(),
                GLOBAL_SCOPE,
                title,
                description,
                originalImageUrl,
                stickerWebpUrl,
                SYSTEM_CREATOR
        );
    }

    public static Achievement createForCampaign(
            String id,
            String campaignId,
            String title,
            String description,
            String originalImageUrl,
            String stickerWebpUrl,
            String narratorEmail
    ) {
        return new Achievement(
                id,
                campaignScope(campaignId),
                title,
                description,
                originalImageUrl,
                stickerWebpUrl,
                Campaign.normalizeEmail(narratorEmail)
        );
    }

    public static Achievement createForCampaign(
            String campaignId,
            String title,
            String description,
            String originalImageUrl,
            String stickerWebpUrl,
            String narratorEmail
    ) {
        return createForCampaign(
                UUID.randomUUID().toString(),
                campaignId,
                title,
                description,
                originalImageUrl,
                stickerWebpUrl,
                narratorEmail
        );
    }

    public static Achievement restore(
            String id,
            String scope,
            String title,
            String description,
            String originalImageUrl,
            String stickerWebpUrl,
            String createdBy
    ) {
        return new Achievement(id, scope, title, description, originalImageUrl, stickerWebpUrl, createdBy);
    }

    public boolean isGlobal() {
        return GLOBAL_SCOPE.equals(this.scope);
    }

    public boolean isAvailableForCampaign(String campaignId) {
        if (campaignId == null || campaignId.isBlank()) {
            return false;
        }
        return isGlobal() || campaignScope(campaignId).equals(this.scope);
    }

    private static String validateScope(String rawScope) {
        String trimmed = requireNonBlank(rawScope, "O escopo da conquista é obrigatório.");
        if (GLOBAL_SCOPE.equals(trimmed)) {
            return GLOBAL_SCOPE;
        }
        if (trimmed.startsWith(CAMPAIGN_SCOPE_PREFIX)
                && !trimmed.substring(CAMPAIGN_SCOPE_PREFIX.length()).isBlank()) {
            return trimmed;
        }
        throw new DomainException(
                "Escopo de conquista inválido '%s'. Esperado 'GLOBAL' ou 'campaign:<campaignId>'."
                        .formatted(trimmed.toLowerCase(Locale.ROOT))
        );
    }

    private static String requireNonBlank(String value, String errorMessage) {
        if (value == null || value.trim().isEmpty()) {
            throw new DomainException(errorMessage);
        }
        return value.trim();
    }
}
