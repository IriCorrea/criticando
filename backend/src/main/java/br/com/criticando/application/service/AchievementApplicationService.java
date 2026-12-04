package br.com.criticando.application.service;

import br.com.criticando.application.port.in.ManageAchievementUseCase;
import br.com.criticando.application.port.out.AchievementRepositoryPort;
import br.com.criticando.application.port.out.CampaignRepositoryPort;
import br.com.criticando.application.port.out.MediaStoragePort;
import br.com.criticando.application.port.out.StickerConverterPort;
import br.com.criticando.domain.exception.DomainException;
import br.com.criticando.domain.exception.ResourceNotFoundException;
import br.com.criticando.domain.model.Achievement;
import br.com.criticando.domain.model.Campaign;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public class AchievementApplicationService implements ManageAchievementUseCase {

    private static final String WEBP_CONTENT_TYPE = "image/webp";
    private static final Map<String, String> SUPPORTED_CONTENT_TYPES = Map.of(
            "image/png", ".png",
            "image/jpeg", ".jpg",
            "image/jpg", ".jpg",
            "image/webp", ".webp"
    );

    private final CampaignRepositoryPort campaignRepositoryPort;
    private final AchievementRepositoryPort achievementRepositoryPort;
    private final StickerConverterPort stickerConverterPort;
    private final MediaStoragePort mediaStoragePort;

    public AchievementApplicationService(
            CampaignRepositoryPort campaignRepositoryPort,
            AchievementRepositoryPort achievementRepositoryPort,
            StickerConverterPort stickerConverterPort,
            MediaStoragePort mediaStoragePort
    ) {
        this.campaignRepositoryPort = Objects.requireNonNull(campaignRepositoryPort, "campaignRepositoryPort é obrigatório.");
        this.achievementRepositoryPort = Objects.requireNonNull(achievementRepositoryPort, "achievementRepositoryPort é obrigatório.");
        this.stickerConverterPort = Objects.requireNonNull(stickerConverterPort, "stickerConverterPort é obrigatório.");
        this.mediaStoragePort = Objects.requireNonNull(mediaStoragePort, "mediaStoragePort é obrigatório.");
    }

    @Override
    public List<Achievement> listAvailableForCampaign(String campaignId, String narratorEmail) {
        Campaign campaign = findAndAuthorizeCampaign(campaignId, narratorEmail);

        List<Achievement> globalAchievements = achievementRepositoryPort.findByScope(Achievement.GLOBAL_SCOPE);
        List<Achievement> campaignAchievements = achievementRepositoryPort.findByScope(
                Achievement.campaignScope(campaign.id())
        );

        List<Achievement> combined = new ArrayList<>(globalAchievements.size() + campaignAchievements.size());
        combined.addAll(globalAchievements);
        combined.addAll(campaignAchievements);
        return Collections.unmodifiableList(combined);
    }

    @Override
    public Achievement createCustomAchievement(CreateAchievementCommand command) {
        if (command == null) {
            throw new DomainException("Os dados para criação da conquista são obrigatórios.");
        }

        Campaign campaign = findAndAuthorizeCampaign(command.campaignId(), command.narratorEmail());

        if (command.imageBytes() == null || command.imageBytes().length == 0) {
            throw new DomainException("O arquivo de imagem da conquista é obrigatório.");
        }

        String normalizedContentType = normalizeContentType(command.contentType());
        String extension = SUPPORTED_CONTENT_TYPES.get(normalizedContentType);
        if (extension == null) {
            throw new DomainException(
                    "Formato de imagem não suportado ('%s'). Utilize PNG, JPG ou WebP."
                            .formatted(normalizedContentType)
            );
        }

        byte[] stickerWebpBytes = stickerConverterPort.convertToWebpSticker(command.imageBytes());
        if (stickerWebpBytes == null || stickerWebpBytes.length == 0) {
            throw new DomainException("Falha ao converter a imagem da conquista para Sticker WebP 512x512.");
        }

        String achievementId = UUID.randomUUID().toString();
        String originalObjectName = "orig-%s%s".formatted(achievementId, extension);
        String stickerObjectName = "sticker-%s.webp".formatted(achievementId);

        String originalImageUrl = mediaStoragePort.uploadMedia(
                originalObjectName,
                command.imageBytes(),
                normalizedContentType
        );
        String stickerWebpUrl = mediaStoragePort.uploadMedia(
                stickerObjectName,
                stickerWebpBytes,
                WEBP_CONTENT_TYPE
        );

        Achievement achievement = Achievement.createForCampaign(
                achievementId,
                campaign.id(),
                command.title(),
                command.description(),
                originalImageUrl,
                stickerWebpUrl,
                command.narratorEmail()
        );

        return achievementRepositoryPort.save(achievement);
    }

    private Campaign findAndAuthorizeCampaign(String campaignId, String narratorEmail) {
        if (campaignId == null || campaignId.isBlank()) {
            throw new DomainException("O identificador da campanha é obrigatório.");
        }
        Campaign campaign = campaignRepositoryPort.findById(campaignId.trim())
                .orElseThrow(() -> new ResourceNotFoundException("Campanha", campaignId.trim()));
        campaign.assertOwnedBy(narratorEmail);
        return campaign;
    }

    private static String normalizeContentType(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            throw new DomainException("O tipo MIME da imagem da conquista é obrigatório.");
        }
        int semicolonIndex = contentType.indexOf(';');
        String clean = semicolonIndex >= 0 ? contentType.substring(0, semicolonIndex) : contentType;
        return clean.trim().toLowerCase(Locale.ROOT);
    }
}
