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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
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

    private static final List<String> DEFAULT_GLOBAL_ORDER = List.of(
            "global-falha-critica-4k",
            "global-sobrevivente-1hp",
            "global-plano-duvidoso",
            "global-ima-de-encrenca",
            "global-diplomacia-improvavel",
            "global-especialista-distracoes",
            "global-virada-de-chave",
            "global-matador-de-gigantes"
    );

    @Override
    public List<Achievement> listAvailableForCampaign(String campaignId, String narratorEmail) {
        Campaign campaign = findAndAuthorizeCampaign(campaignId, narratorEmail);

        List<Achievement> globalAchievements = achievementRepositoryPort.findByScope(Achievement.GLOBAL_SCOPE);
        List<Achievement> campaignAchievements = achievementRepositoryPort.findByScope(
                Achievement.campaignScope(campaign.id())
        );

        Set<String> overriddenGlobalIds = new HashSet<>();
        for (Achievement custom : campaignAchievements) {
            custom.overriddenGlobalAchievementId(campaign.id()).ifPresent(overriddenGlobalIds::add);
        }

        List<Achievement> filteredGlobals = globalAchievements.stream()
                .filter(global -> !overriddenGlobalIds.contains(global.id()))
                .sorted((left, right) -> Integer.compare(globalOrderIndex(left.id()), globalOrderIndex(right.id())))
                .toList();

        List<Achievement> combined = new ArrayList<>(filteredGlobals.size() + campaignAchievements.size());
        combined.addAll(filteredGlobals);
        combined.addAll(campaignAchievements);
        return Collections.unmodifiableList(combined);
    }

    private static int globalOrderIndex(String id) {
        int idx = DEFAULT_GLOBAL_ORDER.indexOf(id);
        return idx >= 0 ? idx : Integer.MAX_VALUE;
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

        String achievementId = UUID.randomUUID().toString();
        UploadedMediaUrls uploadedMedia = convertAndUploadImage(
                achievementId,
                command.imageBytes(),
                command.contentType()
        );

        Achievement achievement = Achievement.createForCampaign(
                achievementId,
                campaign.id(),
                command.title(),
                command.description(),
                uploadedMedia.originalImageUrl(),
                uploadedMedia.stickerWebpUrl(),
                command.narratorEmail()
        );

        return achievementRepositoryPort.save(achievement);
    }

    @Override
    public Achievement updateAchievement(UpdateAchievementCommand command) {
        if (command == null) {
            throw new DomainException("Os dados para edição da conquista são obrigatórios.");
        }

        Campaign campaign = findAndAuthorizeCampaign(command.campaignId(), command.narratorEmail());
        if (command.achievementId() == null || command.achievementId().isBlank()) {
            throw new DomainException("O identificador da conquista é obrigatório.");
        }

        String cleanAchievementId = command.achievementId().trim();
        Achievement existing = achievementRepositoryPort.findById(cleanAchievementId)
                .orElseThrow(() -> new ResourceNotFoundException("Conquista", cleanAchievementId));

        if (!existing.isAvailableForCampaign(campaign.id())) {
            throw new ResourceNotFoundException("Conquista", cleanAchievementId);
        }

        String originalImageUrl = existing.originalImageUrl();
        String stickerWebpUrl = existing.stickerWebpUrl();

        if (command.imageBytes() != null && command.imageBytes().length > 0) {
            String assetKey = UUID.randomUUID().toString();
            UploadedMediaUrls uploadedMedia = convertAndUploadImage(
                    assetKey,
                    command.imageBytes(),
                    command.contentType()
            );
            originalImageUrl = uploadedMedia.originalImageUrl();
            stickerWebpUrl = uploadedMedia.stickerWebpUrl();
        }

        Achievement updated;
        if (existing.isGlobal()) {
            String overrideId = Achievement.campaignOverrideId(existing.id(), campaign.id());
            updated = Achievement.createForCampaign(
                    overrideId,
                    campaign.id(),
                    command.title(),
                    command.description(),
                    originalImageUrl,
                    stickerWebpUrl,
                    command.narratorEmail()
            );
        } else {
            updated = existing.withUpdates(
                    command.title(),
                    command.description(),
                    originalImageUrl,
                    stickerWebpUrl
            );
        }

        return achievementRepositoryPort.save(updated);
    }

    private UploadedMediaUrls convertAndUploadImage(String assetKey, byte[] imageBytes, String contentType) {
        String normalizedContentType = normalizeContentType(contentType);
        String extension = SUPPORTED_CONTENT_TYPES.get(normalizedContentType);
        if (extension == null) {
            throw new DomainException(
                    "Formato de imagem não suportado ('%s'). Utilize PNG, JPG ou WebP."
                            .formatted(normalizedContentType)
            );
        }

        byte[] stickerWebpBytes = stickerConverterPort.convertToWebpSticker(imageBytes);
        if (stickerWebpBytes == null || stickerWebpBytes.length == 0) {
            throw new DomainException("Falha ao converter a imagem da conquista para Sticker WebP 512x512.");
        }

        String originalObjectName = "orig-%s%s".formatted(assetKey, extension);
        String stickerObjectName = "sticker-%s.webp".formatted(assetKey);

        String originalImageUrl = mediaStoragePort.uploadMedia(
                originalObjectName,
                imageBytes,
                normalizedContentType
        );
        String stickerWebpUrl = mediaStoragePort.uploadMedia(
                stickerObjectName,
                stickerWebpBytes,
                WEBP_CONTENT_TYPE
        );
        return new UploadedMediaUrls(originalImageUrl, stickerWebpUrl);
    }

    private record UploadedMediaUrls(String originalImageUrl, String stickerWebpUrl) {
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
