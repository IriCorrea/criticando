package br.com.criticando.application.service;

import br.com.criticando.application.port.in.AwardTrophyUseCase;
import br.com.criticando.application.port.out.AchievementRepositoryPort;
import br.com.criticando.application.port.out.CampaignRepositoryPort;
import br.com.criticando.application.port.out.TrophyRepositoryPort;
import br.com.criticando.application.port.out.WhatsappGatewayPort;
import br.com.criticando.domain.exception.DomainException;
import br.com.criticando.domain.exception.ResourceNotFoundException;
import br.com.criticando.domain.exception.TrophyAlreadyAwardedException;
import br.com.criticando.domain.model.Achievement;
import br.com.criticando.domain.model.Campaign;
import br.com.criticando.domain.model.PlayerName;
import br.com.criticando.domain.model.Trophy;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

public class AwardTrophyApplicationService implements AwardTrophyUseCase {

    private final CampaignRepositoryPort campaignRepositoryPort;
    private final AchievementRepositoryPort achievementRepositoryPort;
    private final TrophyRepositoryPort trophyRepositoryPort;
    private final WhatsappGatewayPort whatsappGatewayPort;
    private final Clock clock;

    public AwardTrophyApplicationService(
            CampaignRepositoryPort campaignRepositoryPort,
            AchievementRepositoryPort achievementRepositoryPort,
            TrophyRepositoryPort trophyRepositoryPort,
            WhatsappGatewayPort whatsappGatewayPort
    ) {
        this(
                campaignRepositoryPort,
                achievementRepositoryPort,
                trophyRepositoryPort,
                whatsappGatewayPort,
                Clock.systemUTC()
        );
    }

    public AwardTrophyApplicationService(
            CampaignRepositoryPort campaignRepositoryPort,
            AchievementRepositoryPort achievementRepositoryPort,
            TrophyRepositoryPort trophyRepositoryPort,
            WhatsappGatewayPort whatsappGatewayPort,
            Clock clock
    ) {
        this.campaignRepositoryPort = Objects.requireNonNull(campaignRepositoryPort, "campaignRepositoryPort é obrigatório.");
        this.achievementRepositoryPort = Objects.requireNonNull(achievementRepositoryPort, "achievementRepositoryPort é obrigatório.");
        this.trophyRepositoryPort = Objects.requireNonNull(trophyRepositoryPort, "trophyRepositoryPort é obrigatório.");
        this.whatsappGatewayPort = Objects.requireNonNull(whatsappGatewayPort, "whatsappGatewayPort é obrigatório.");
        this.clock = Objects.requireNonNull(clock, "clock é obrigatório.");
    }

    @Override
    public Trophy awardTrophy(AwardTrophyCommand command) {
        if (command == null) {
            throw new DomainException("Os dados para concessão do troféu são obrigatórios.");
        }
        if (command.campaignId() == null || command.campaignId().isBlank()) {
            throw new DomainException("O identificador da campanha é obrigatório.");
        }
        if (command.achievementId() == null || command.achievementId().isBlank()) {
            throw new DomainException("O identificador da conquista é obrigatório.");
        }

        Campaign campaign = campaignRepositoryPort.findById(command.campaignId().trim())
                .orElseThrow(() -> new ResourceNotFoundException("Campanha", command.campaignId().trim()));
        campaign.assertOwnedBy(command.narratorEmail());

        Achievement achievement = achievementRepositoryPort.findById(command.achievementId().trim())
                .orElseThrow(() -> new ResourceNotFoundException("Conquista", command.achievementId().trim()));

        PlayerName playerName = PlayerName.of(command.playerName());
        Trophy trophy = Trophy.award(
                campaign,
                achievement,
                playerName,
                command.narratorEmail(),
                Instant.now(clock)
        );

        if (trophyRepositoryPort.existsById(trophy.id())) {
            throw new TrophyAlreadyAwardedException(
                    trophy.id(),
                    campaign.id(),
                    playerName.displayName(),
                    achievement.id()
            );
        }

        whatsappGatewayPort.sendSticker(campaign.whatsappTarget(), achievement.stickerWebpUrl());
        whatsappGatewayPort.sendTextMessage(campaign.whatsappTarget(), formatAnnouncementMessage(campaign, trophy));

        return trophyRepositoryPort.save(trophy);
    }

    private static String formatAnnouncementMessage(Campaign campaign, Trophy trophy) {
        return """
                🏆 *Conquista Desbloqueada em %s!*
                🎲 *Jogador:* %s
                ✨ *%s*
                _%s_""".formatted(
                campaign.name(),
                trophy.playerDisplayName(),
                trophy.achievementTitle(),
                trophy.achievementDescription()
        );
    }
}
