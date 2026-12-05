package br.com.criticando.domain.model;

import br.com.criticando.domain.exception.DomainException;

import java.time.Instant;

public record Trophy(
        String id,
        String campaignId,
        PlayerName playerName,
        String achievementId,
        String achievementTitle,
        String achievementDescription,
        String originalImageUrl,
        String awardedBy,
        Instant awardedAt
) {

    public Trophy {
        campaignId = requireNonBlank(campaignId, "O identificador da campanha do troféu é obrigatório.");
        if (playerName == null) {
            throw new DomainException("O nome do jogador do troféu é obrigatório.");
        }
        achievementId = requireNonBlank(achievementId, "O identificador da conquista do troféu é obrigatório.");

        String expectedId = buildDeterministicId(campaignId, playerName, achievementId);
        id = requireNonBlank(id, "O identificador determinístico do troféu é obrigatório.");
        if (!expectedId.equals(id)) {
            throw new DomainException(
                    "ID de troféu inconsistente: esperado '%s', recebido '%s'.".formatted(expectedId, id)
            );
        }

        achievementTitle = requireNonBlank(achievementTitle, "O título da conquista do troféu é obrigatório.");
        achievementDescription = requireNonBlank(achievementDescription, "A descrição da conquista do troféu é obrigatória.");
        originalImageUrl = requireNonBlank(originalImageUrl, "A URL da imagem do troféu é obrigatória.");
        awardedBy = Campaign.normalizeEmail(awardedBy);
        if (awardedAt == null) {
            throw new DomainException("A data de premiação do troféu é obrigatória.");
        }
    }

    public static String buildDeterministicId(String campaignId, PlayerName playerName, String achievementId) {
        String cleanCampaignId = requireNonBlank(campaignId, "O identificador da campanha é obrigatório.");
        if (playerName == null) {
            throw new DomainException("O nome do jogador é obrigatório.");
        }
        String cleanAchievementId = requireNonBlank(achievementId, "O identificador da conquista é obrigatório.");
        return "%s_%s_%s".formatted(cleanCampaignId, playerName.normalizedKey(), cleanAchievementId);
    }

    public static Trophy award(
            Campaign campaign,
            Achievement achievement,
            PlayerName playerName,
            String awardedBy
    ) {
        return award(campaign, achievement, playerName, awardedBy, Instant.now());
    }

    public static Trophy award(
            Campaign campaign,
            Achievement achievement,
            PlayerName playerName,
            String awardedBy,
            Instant awardedAt
    ) {
        if (campaign == null) {
            throw new DomainException("A campanha é obrigatória para conceder um troféu.");
        }
        if (achievement == null) {
            throw new DomainException("A conquista é obrigatória para conceder um troféu.");
        }
        if (playerName == null) {
            throw new DomainException("O nome do jogador é obrigatório para conceder um troféu.");
        }

        campaign.assertOwnedBy(awardedBy);

        if (!achievement.isAvailableForCampaign(campaign.id())) {
            throw new DomainException(
                    "A conquista '%s' não pertence ao escopo global nem à campanha '%s'."
                            .formatted(achievement.id(), campaign.id())
            );
        }

        String deterministicId = buildDeterministicId(campaign.id(), playerName, achievement.id());
        return new Trophy(
                deterministicId,
                campaign.id(),
                playerName,
                achievement.id(),
                achievement.title(),
                achievement.description(),
                achievement.originalImageUrl(),
                awardedBy,
                awardedAt
        );
    }

    public static Trophy restore(
            String id,
            String campaignId,
            String playerDisplayName,
            String playerNormalizedKey,
            String achievementId,
            String achievementTitle,
            String achievementDescription,
            String originalImageUrl,
            String awardedBy,
            Instant awardedAt
    ) {
        return new Trophy(
                id,
                campaignId,
                new PlayerName(playerDisplayName, playerNormalizedKey),
                achievementId,
                achievementTitle,
                achievementDescription,
                originalImageUrl,
                awardedBy,
                awardedAt
        );
    }

    public String playerDisplayName() {
        return playerName.displayName();
    }

    public String playerNormalizedKey() {
        return playerName.normalizedKey();
    }

    private static String requireNonBlank(String value, String errorMessage) {
        if (value == null || value.trim().isEmpty()) {
            throw new DomainException(errorMessage);
        }
        return value.trim();
    }
}
