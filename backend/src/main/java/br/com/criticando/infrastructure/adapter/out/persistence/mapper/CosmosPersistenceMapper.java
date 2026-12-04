package br.com.criticando.infrastructure.adapter.out.persistence.mapper;

import br.com.criticando.domain.model.Achievement;
import br.com.criticando.domain.model.Campaign;
import br.com.criticando.domain.model.CampaignSlug;
import br.com.criticando.domain.model.Trophy;
import br.com.criticando.infrastructure.adapter.out.persistence.document.AchievementDocument;
import br.com.criticando.infrastructure.adapter.out.persistence.document.CampaignDocument;
import br.com.criticando.infrastructure.adapter.out.persistence.document.TrophyDocument;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class CosmosPersistenceMapper {

    public CampaignDocument toDocument(Campaign campaign) {
        return new CampaignDocument(
                campaign.id(),
                campaign.narratorEmail(),
                campaign.name(),
                campaign.publicSlug().value(),
                campaign.whatsappTarget(),
                campaign.createdAt().toString()
        );
    }

    public Campaign toDomain(CampaignDocument document) {
        return Campaign.restore(
                document.getId(),
                document.getNarratorEmail(),
                document.getName(),
                CampaignSlug.of(document.getPublicSlug()),
                document.getWhatsappTarget(),
                Instant.parse(document.getCreatedAt())
        );
    }

    public AchievementDocument toDocument(Achievement achievement) {
        return new AchievementDocument(
                achievement.id(),
                achievement.scope(),
                achievement.title(),
                achievement.description(),
                achievement.originalImageUrl(),
                achievement.stickerWebpUrl(),
                achievement.createdBy()
        );
    }

    public Achievement toDomain(AchievementDocument document) {
        return Achievement.restore(
                document.getId(),
                document.getScope(),
                document.getTitle(),
                document.getDescription(),
                document.getOriginalImageUrl(),
                document.getStickerWebpUrl(),
                document.getCreatedBy()
        );
    }

    public TrophyDocument toDocument(Trophy trophy) {
        return new TrophyDocument(
                trophy.id(),
                trophy.campaignId(),
                trophy.playerDisplayName(),
                trophy.playerNormalizedKey(),
                trophy.achievementId(),
                trophy.achievementTitle(),
                trophy.achievementDescription(),
                trophy.originalImageUrl(),
                trophy.awardedBy(),
                trophy.awardedAt().toString()
        );
    }

    public Trophy toDomain(TrophyDocument document) {
        return Trophy.restore(
                document.getId(),
                document.getCampaignId(),
                document.getPlayerDisplayName(),
                document.getPlayerNormalizedKey(),
                document.getAchievementId(),
                document.getAchievementTitle(),
                document.getAchievementDescription(),
                document.getOriginalImageUrl(),
                document.getAwardedBy(),
                Instant.parse(document.getAwardedAt())
        );
    }
}
