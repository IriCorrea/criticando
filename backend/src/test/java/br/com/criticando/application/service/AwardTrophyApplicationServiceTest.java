package br.com.criticando.application.service;

import br.com.criticando.application.port.in.AwardTrophyUseCase.AwardTrophyCommand;
import br.com.criticando.application.port.out.AchievementRepositoryPort;
import br.com.criticando.application.port.out.CampaignRepositoryPort;
import br.com.criticando.application.port.out.TrophyRepositoryPort;
import br.com.criticando.application.port.out.WhatsappGatewayPort;
import br.com.criticando.domain.exception.ResourceNotFoundException;
import br.com.criticando.domain.exception.TrophyAlreadyAwardedException;
import br.com.criticando.domain.exception.UnauthorizedCampaignAccessException;
import br.com.criticando.domain.model.Achievement;
import br.com.criticando.domain.model.Campaign;
import br.com.criticando.domain.model.CampaignSlug;
import br.com.criticando.domain.model.Trophy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AwardTrophyApplicationServiceTest {

    private static final Instant AWARDED_AT = Instant.parse("2026-12-04T21:00:00Z");

    @Mock
    private CampaignRepositoryPort campaignRepositoryPort;

    @Mock
    private AchievementRepositoryPort achievementRepositoryPort;

    @Mock
    private TrophyRepositoryPort trophyRepositoryPort;

    @Mock
    private WhatsappGatewayPort whatsappGatewayPort;

    private AwardTrophyApplicationService service;

    private Campaign campaign;
    private Achievement achievement;

    @BeforeEach
    void setUp() {
        service = new AwardTrophyApplicationService(
                campaignRepositoryPort,
                achievementRepositoryPort,
                trophyRepositoryPort,
                whatsappGatewayPort,
                Clock.fixed(AWARDED_AT, ZoneOffset.UTC)
        );
        campaign = Campaign.restore(
                "camp123",
                "narrador@gmail.com",
                "A Maldição de Strahd",
                CampaignSlug.of("a-maldicao-de-strahd-9f3a"),
                "120363044918273645@g.us",
                AWARDED_AT.minusSeconds(3600)
        );
        achievement = Achievement.restore(
                "ach456",
                Achievement.GLOBAL_SCOPE,
                "Acerto Crítico!",
                "Tirou 20 natural no momento decisivo da cena.",
                "https://storage.example/achievements/orig-123.png",
                "https://storage.example/achievements/sticker-123.webp",
                Achievement.SYSTEM_CREATOR
        );
    }

    @Test
    @DisplayName("Deve validar unicidade, enviar Sticker WebP seguido de mensagem no WhatsApp e persistir o troféu")
    void shouldAwardTrophyWithSequentialWhatsappDeliveryAndPersist() {
        when(campaignRepositoryPort.findById("camp123")).thenReturn(Optional.of(campaign));
        when(achievementRepositoryPort.findById("ach456")).thenReturn(Optional.of(achievement));
        when(trophyRepositoryPort.existsById("camp123_aragorn_ach456")).thenReturn(false);
        when(trophyRepositoryPort.save(any(Trophy.class))).thenAnswer(inv -> inv.getArgument(0));

        Trophy awarded = service.awardTrophy(new AwardTrophyCommand(
                "camp123",
                "narrador@gmail.com",
                "ach456",
                "  Aragorn  "
        ));

        assertThat(awarded.id()).isEqualTo("camp123_aragorn_ach456");
        assertThat(awarded.playerDisplayName()).isEqualTo("Aragorn");
        assertThat(awarded.playerNormalizedKey()).isEqualTo("aragorn");
        assertThat(awarded.awardedAt()).isEqualTo(AWARDED_AT);

        InOrder inOrder = inOrder(trophyRepositoryPort, whatsappGatewayPort);
        inOrder.verify(trophyRepositoryPort).existsById("camp123_aragorn_ach456");
        inOrder.verify(whatsappGatewayPort).sendSticker(
                "120363044918273645@g.us",
                "https://storage.example/achievements/sticker-123.webp"
        );
        inOrder.verify(whatsappGatewayPort).sendTextMessage(
                eq("120363044918273645@g.us"),
                contains("Aragorn")
        );
        inOrder.verify(trophyRepositoryPort).save(awarded);
    }

    @Test
    @DisplayName("Deve bloquear conquista duplicada para o mesmo jogador (mesmo com acentos/caixa diferente) sem enviar WhatsApp")
    void shouldBlockDuplicateTrophyForNormalizedPlayerWithoutSendingWhatsapp() {
        when(campaignRepositoryPort.findById("camp123")).thenReturn(Optional.of(campaign));
        when(achievementRepositoryPort.findById("ach456")).thenReturn(Optional.of(achievement));
        when(trophyRepositoryPort.existsById("camp123_aragorn_ach456")).thenReturn(true);

        assertThatThrownBy(() -> service.awardTrophy(new AwardTrophyCommand(
                "camp123",
                "narrador@gmail.com",
                "ach456",
                "  ÁRÁGÕRN "
        ))).isInstanceOf(TrophyAlreadyAwardedException.class)
                .satisfies(ex -> {
                    TrophyAlreadyAwardedException duplicateEx = (TrophyAlreadyAwardedException) ex;
                    assertThat(duplicateEx.trophyId()).isEqualTo("camp123_aragorn_ach456");
                    assertThat(duplicateEx.campaignId()).isEqualTo("camp123");
                    assertThat(duplicateEx.achievementId()).isEqualTo("ach456");
                });

        verifyNoInteractions(whatsappGatewayPort);
        verify(trophyRepositoryPort, never()).save(any());
    }

    @Test
    @DisplayName("Deve rejeitar concessão por narrador diferente do proprietário da campanha")
    void shouldRejectUnauthorizedNarrator() {
        when(campaignRepositoryPort.findById("camp123")).thenReturn(Optional.of(campaign));

        assertThatThrownBy(() -> service.awardTrophy(new AwardTrophyCommand(
                "camp123",
                "outro.narrador@gmail.com",
                "ach456",
                "Aragorn"
        ))).isInstanceOf(UnauthorizedCampaignAccessException.class);

        verifyNoInteractions(achievementRepositoryPort, trophyRepositoryPort, whatsappGatewayPort);
    }

    @Test
    @DisplayName("Deve lançar ResourceNotFoundException quando campanha ou conquista não existir")
    void shouldThrowResourceNotFoundWhenCampaignOrAchievementMissing() {
        when(campaignRepositoryPort.findById("inexistente")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.awardTrophy(new AwardTrophyCommand(
                "inexistente", "narrador@gmail.com", "ach456", "Aragorn"
        ))).isInstanceOf(ResourceNotFoundException.class);

        when(campaignRepositoryPort.findById("camp123")).thenReturn(Optional.of(campaign));
        when(achievementRepositoryPort.findById("ach-inexistente")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.awardTrophy(new AwardTrophyCommand(
                "camp123", "narrador@gmail.com", "ach-inexistente", "Aragorn"
        ))).isInstanceOf(ResourceNotFoundException.class);
    }
}
