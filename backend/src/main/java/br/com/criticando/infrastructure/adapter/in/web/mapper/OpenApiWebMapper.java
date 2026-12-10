package br.com.criticando.infrastructure.adapter.in.web.mapper;

import br.com.criticando.application.port.in.AwardTrophyUseCase.AwardTrophyCommand;
import br.com.criticando.application.port.in.ManageAchievementUseCase.CreateAchievementCommand;
import br.com.criticando.application.port.in.ManageAchievementUseCase.UpdateAchievementCommand;
import br.com.criticando.application.port.in.ManageCampaignUseCase.CreateCampaignCommand;
import br.com.criticando.application.port.in.ManageCampaignUseCase.UpdateCampaignCommand;
import br.com.criticando.application.port.in.ProcessWhatsappCommandUseCase.IncomingWhatsappMessage;
import br.com.criticando.application.port.in.ProcessWhatsappCommandUseCase.WhatsappCommandResult;
import br.com.criticando.application.port.in.QueryPublicMuralUseCase.PublicMuralView;
import br.com.criticando.application.port.in.WhatsappLifecycleUseCase.WhatsappGatewaySnapshot;
import br.com.criticando.domain.model.Achievement;
import br.com.criticando.domain.model.Campaign;
import br.com.criticando.domain.model.GatewayQrState;
import br.com.criticando.domain.model.GatewayStatus;
import br.com.criticando.domain.model.Trophy;
import br.com.criticando.domain.model.WhatsappGroupInviteResolution;
import br.com.criticando.infrastructure.adapter.in.web.dto.AchievementResponse;
import br.com.criticando.infrastructure.adapter.in.web.dto.AwardTrophyRequest;
import br.com.criticando.infrastructure.adapter.in.web.dto.CampaignResponse;
import br.com.criticando.infrastructure.adapter.in.web.dto.CreateCampaignRequest;
import br.com.criticando.infrastructure.adapter.in.web.dto.PublicMuralResponse;
import br.com.criticando.infrastructure.adapter.in.web.dto.ResolveWhatsappGroupInviteResponse;
import br.com.criticando.infrastructure.adapter.in.web.dto.TrophyResponse;
import br.com.criticando.infrastructure.adapter.in.web.dto.UpdateCampaignRequest;
import br.com.criticando.infrastructure.adapter.in.web.dto.WhatsappGatewayStatus;
import br.com.criticando.infrastructure.adapter.in.web.dto.WhatsappQrResponse;
import br.com.criticando.infrastructure.adapter.in.web.dto.WhatsappStatusResponse;
import br.com.criticando.infrastructure.adapter.in.web.dto.WhatsappWebhookEvolutionData;
import br.com.criticando.infrastructure.adapter.in.web.dto.WhatsappWebhookMessageContent;
import br.com.criticando.infrastructure.adapter.in.web.dto.WhatsappWebhookMessageKey;
import br.com.criticando.infrastructure.adapter.in.web.dto.WhatsappWebhookRequest;
import br.com.criticando.infrastructure.adapter.in.web.dto.WhatsappWebhookResponse;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

@Component
public class OpenApiWebMapper {

    public CreateCampaignCommand toCreateCampaignCommand(CreateCampaignRequest request, String narratorEmail) {
        return new CreateCampaignCommand(
                narratorEmail,
                request.getName(),
                request.getWhatsappTarget()
        );
    }

    public UpdateCampaignCommand toUpdateCampaignCommand(
            String campaignId,
            UpdateCampaignRequest request,
            String narratorEmail
    ) {
        return new UpdateCampaignCommand(
                campaignId,
                narratorEmail,
                request.getName(),
                request.getWhatsappTarget()
        );
    }

    public CampaignResponse toCampaignResponse(Campaign campaign) {
        return new CampaignResponse(
                campaign.id(),
                campaign.narratorEmail(),
                campaign.name(),
                campaign.publicSlug().value(),
                campaign.whatsappTarget(),
                toUtcOffsetDateTime(campaign.createdAt())
        );
    }

    public List<CampaignResponse> toCampaignResponseList(List<Campaign> campaigns) {
        return campaigns.stream().map(this::toCampaignResponse).toList();
    }

    public CreateAchievementCommand toCreateAchievementCommand(
            String campaignId,
            String narratorEmail,
            String title,
            String description,
            byte[] imageBytes,
            String contentType,
            String originalFilename
    ) {
        return new CreateAchievementCommand(
                campaignId,
                narratorEmail,
                title,
                description,
                imageBytes,
                contentType,
                originalFilename
        );
    }

    public UpdateAchievementCommand toUpdateAchievementCommand(
            String campaignId,
            String achievementId,
            String narratorEmail,
            String title,
            String description,
            byte[] imageBytes,
            String contentType,
            String originalFilename
    ) {
        return new UpdateAchievementCommand(
                campaignId,
                achievementId,
                narratorEmail,
                title,
                description,
                imageBytes,
                contentType,
                originalFilename
        );
    }

    public AchievementResponse toAchievementResponse(Achievement achievement) {
        return new AchievementResponse(
                achievement.id(),
                achievement.scope(),
                achievement.title(),
                achievement.description(),
                URI.create(achievement.originalImageUrl()),
                URI.create(achievement.stickerWebpUrl()),
                achievement.createdBy()
        );
    }

    public List<AchievementResponse> toAchievementResponseList(List<Achievement> achievements) {
        return achievements.stream().map(this::toAchievementResponse).toList();
    }

    public AwardTrophyCommand toAwardTrophyCommand(
            String campaignId,
            String narratorEmail,
            AwardTrophyRequest request
    ) {
        return new AwardTrophyCommand(
                campaignId,
                narratorEmail,
                request.getAchievementId(),
                request.getPlayerName()
        );
    }

    public TrophyResponse toTrophyResponse(Trophy trophy) {
        return new TrophyResponse(
                trophy.id(),
                trophy.campaignId(),
                trophy.playerDisplayName(),
                trophy.playerNormalizedKey(),
                trophy.achievementId(),
                trophy.achievementTitle(),
                trophy.achievementDescription(),
                URI.create(trophy.originalImageUrl()),
                trophy.awardedBy(),
                toUtcOffsetDateTime(trophy.awardedAt())
        );
    }

    public PublicMuralResponse toPublicMuralResponse(PublicMuralView view) {
        List<TrophyResponse> trophies = view.trophies().stream()
                .map(this::toTrophyResponse)
                .toList();
        return new PublicMuralResponse(
                view.campaignName(),
                view.publicSlug(),
                view.totalUnlocked(),
                view.players(),
                trophies
        );
    }

    public WhatsappStatusResponse toWhatsappStatusResponse(WhatsappGatewaySnapshot snapshot) {
        WhatsappStatusResponse response = new WhatsappStatusResponse(mapGatewayStatus(snapshot.status()));
        snapshot.lastActivityAt()
                .map(OpenApiWebMapper::toUtcOffsetDateTime)
                .ifPresent(response::setLastActivityAt);
        return response;
    }

    public WhatsappQrResponse toWhatsappQrResponse(GatewayQrState state) {
        WhatsappQrResponse response = new WhatsappQrResponse(
                mapGatewayStatus(state.status()),
                state.connected(),
                state.qrAvailable()
        );
        response.setQr(state.qr());
        response.setQrDataUrl(state.qrDataUrl());
        response.setUpdatedAt(toUtcOffsetDateTime(state.updatedAt()));
        response.setMessage(state.message());
        return response;
    }

    public ResolveWhatsappGroupInviteResponse toResolveWhatsappGroupInviteResponse(
            WhatsappGroupInviteResolution resolution
    ) {
        ResolveWhatsappGroupInviteResponse response = new ResolveWhatsappGroupInviteResponse(
                resolution.groupJid(),
                resolution.alreadyMember()
        );
        response.setSubject(resolution.subject());
        response.setInviteCode(resolution.inviteCode());
        return response;
    }

    public IncomingWhatsappMessage toIncomingWhatsappMessage(WhatsappWebhookRequest request) {
        if (request == null) {
            return new IncomingWhatsappMessage(null, null, false);
        }

        String chatId = firstNonBlank(request.getChatId(), extractNestedChatId(request.getData()));
        String text = firstNonBlank(request.getText(), extractNestedText(request.getData()));
        boolean fromMe = resolveFromMe(request);

        return new IncomingWhatsappMessage(chatId, text, fromMe);
    }

    public WhatsappWebhookResponse toWhatsappWebhookResponse(WhatsappCommandResult result) {
        WhatsappWebhookResponse response = new WhatsappWebhookResponse(result.processed());
        response.setCommand(result.command());
        response.setMessage(result.message());
        return response;
    }

    private static WhatsappGatewayStatus mapGatewayStatus(GatewayStatus status) {
        return switch (status) {
            case SLEEPING -> WhatsappGatewayStatus.SLEEPING;
            case STARTING -> WhatsappGatewayStatus.STARTING;
            case QR_PENDING -> WhatsappGatewayStatus.QR_PENDING;
            case READY -> WhatsappGatewayStatus.READY;
        };
    }

    private static OffsetDateTime toUtcOffsetDateTime(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    private static String extractNestedChatId(WhatsappWebhookEvolutionData data) {
        if (data == null) {
            return null;
        }
        WhatsappWebhookMessageKey key = data.getKey();
        return key != null ? key.getRemoteJid() : null;
    }

    private static String extractNestedText(WhatsappWebhookEvolutionData data) {
        if (data == null) {
            return null;
        }
        WhatsappWebhookMessageContent message = data.getMessage();
        if (message == null) {
            return null;
        }
        if (message.getConversation() != null && !message.getConversation().isBlank()) {
            return message.getConversation();
        }
        if (message.getExtendedTextMessage() != null) {
            return message.getExtendedTextMessage().getText();
        }
        return null;
    }

    private static boolean resolveFromMe(WhatsappWebhookRequest request) {
        if (request.getFromMe() != null) {
            return request.getFromMe();
        }
        WhatsappWebhookEvolutionData data = request.getData();
        if (data != null && data.getKey() != null && data.getKey().getFromMe() != null) {
            return data.getKey().getFromMe();
        }
        return false;
    }

    private static String firstNonBlank(String primary, String fallback) {
        if (primary != null && !primary.isBlank()) {
            return primary;
        }
        return fallback;
    }
}
