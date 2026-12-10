package br.com.criticando.application.service;

import br.com.criticando.application.port.in.ManageCampaignUseCase.CreateCampaignCommand;
import br.com.criticando.application.port.in.ResolveWhatsappGroupInviteUseCase;
import br.com.criticando.application.port.out.CampaignRepositoryPort;
import br.com.criticando.domain.exception.DomainException;
import br.com.criticando.domain.exception.ResourceNotFoundException;
import br.com.criticando.domain.exception.UnauthorizedCampaignAccessException;
import br.com.criticando.domain.exception.WhatsappGatewayStateException;
import br.com.criticando.domain.model.Campaign;
import br.com.criticando.domain.model.CampaignSlug;
import br.com.criticando.domain.model.WhatsappGroupInviteResolution;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CampaignApplicationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-04T20:00:00Z");

    @Mock
    private CampaignRepositoryPort campaignRepositoryPort;

    @Mock
    private ResolveWhatsappGroupInviteUseCase resolveWhatsappGroupInviteUseCase;

    private CampaignApplicationService service;

    @BeforeEach
    void setUp() {
        service = new CampaignApplicationService(
                campaignRepositoryPort,
                resolveWhatsappGroupInviteUseCase,
                Clock.fixed(NOW, ZoneOffset.UTC)
        );
    }

    @Test
    @DisplayName("Deve criar campanha passando diretamente um JID @g.us e persistir normalmente sem chamar o resolver")
    void shouldCreateCampaignWithNormalizedEmailAndUniqueSlug() {
        when(campaignRepositoryPort.findByPublicSlug(anyString())).thenReturn(Optional.empty());
        when(campaignRepositoryPort.save(any(Campaign.class))).thenAnswer(inv -> inv.getArgument(0));

        Campaign created = service.createCampaign(new CreateCampaignCommand(
                "  Narrador.RPG@Gmail.com ",
                "A Maldição de Strahd",
                "120363044918273645@g.us"
        ));

        assertThat(created.id()).isNotBlank();
        assertThat(created.narratorEmail()).isEqualTo("narrador.rpg@gmail.com");
        assertThat(created.name()).isEqualTo("A Maldição de Strahd");
        assertThat(created.publicSlug().value()).startsWith("a-maldicao-de-strahd-");
        assertThat(created.whatsappTarget()).isEqualTo("120363044918273645@g.us");
        assertThat(created.createdAt()).isEqualTo(NOW);
        verify(campaignRepositoryPort).save(created);
        verifyNoInteractions(resolveWhatsappGroupInviteUseCase);
    }

    @Test
    @DisplayName("Deve resolver link de convite com query params e persistir exclusivamente o groupJid (@g.us), nunca a URL")
    void shouldResolveWhatsappInviteLinkWhenCreatingCampaign() {
        String rawInviteUrl = "https://chat.whatsapp.com/H7hsAZfXNJA00A0WUDADmr?s=sh&p=a&iam=2";
        when(resolveWhatsappGroupInviteUseCase.resolveGroupInvite(rawInviteUrl))
                .thenReturn(new WhatsappGroupInviteResolution(
                        "120363555444333@g.us",
                        "Mesa de Baróvia",
                        "H7hsAZfXNJA00A0WUDADmr",
                        false
                ));
        when(campaignRepositoryPort.findByPublicSlug(anyString())).thenReturn(Optional.empty());
        when(campaignRepositoryPort.save(any(Campaign.class))).thenAnswer(inv -> inv.getArgument(0));

        Campaign created = service.createCampaign(new CreateCampaignCommand(
                "narrador@gmail.com",
                "Mesa de Baróvia",
                "  " + rawInviteUrl + "  "
        ));

        ArgumentCaptor<Campaign> savedCaptor = ArgumentCaptor.forClass(Campaign.class);
        verify(campaignRepositoryPort).save(savedCaptor.capture());

        Campaign persisted = savedCaptor.getValue();
        assertThat(persisted.whatsappTarget()).isEqualTo("120363555444333@g.us");
        assertThat(persisted.whatsappTarget()).doesNotContain("chat.whatsapp.com");
        assertThat(persisted.whatsappTarget()).endsWith("@g.us");
        assertThat(created.whatsappTarget()).isEqualTo("120363555444333@g.us");
        verify(resolveWhatsappGroupInviteUseCase).resolveGroupInvite(rawInviteUrl);
    }

    @Test
    @DisplayName("Deve falhar e NÃO persistir a campanha quando a resolução do link de convite falhar")
    void shouldFailAndNotPersistWhenInviteResolutionFails() {
        String rawInviteUrl = "https://chat.whatsapp.com/H7hsAZfXNJA00A0WUDADmr?s=sh&p=a&iam=2";
        when(resolveWhatsappGroupInviteUseCase.resolveGroupInvite(rawInviteUrl))
                .thenThrow(new WhatsappGatewayStateException(
                        "WHATSAPP_NOT_READY",
                        "Sessão do WhatsApp ainda não está conectada."
                ));

        assertThatThrownBy(() -> service.createCampaign(new CreateCampaignCommand(
                "narrador@gmail.com",
                "Mesa de Baróvia",
                rawInviteUrl
        )))
                .isInstanceOf(WhatsappGatewayStateException.class)
                .hasMessageContaining("não está conectada");

        verify(campaignRepositoryPort, never()).save(any(Campaign.class));
    }

    @Test
    @DisplayName("Deve falhar e NÃO persistir a campanha quando o resolver não retornar um JID de grupo (@g.us) válido")
    void shouldFailAndNotPersistWhenResolvedTargetIsNotGroupJid() {
        String rawInviteUrl = "https://chat.whatsapp.com/H7hsAZfXNJA00A0WUDADmr";
        when(resolveWhatsappGroupInviteUseCase.resolveGroupInvite(rawInviteUrl))
                .thenReturn(new WhatsappGroupInviteResolution(
                        "5511988887777@s.whatsapp.net",
                        null,
                        "H7hsAZfXNJA00A0WUDADmr",
                        true
                ));

        assertThatThrownBy(() -> service.createCampaign(new CreateCampaignCommand(
                "narrador@gmail.com",
                "Mesa de Baróvia",
                rawInviteUrl
        )))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("@g.us");

        verify(campaignRepositoryPort, never()).save(any(Campaign.class));
    }

    @Test
    @DisplayName("Deve preservar número de telefone puramente numérico sem tentar resolver como convite")
    void shouldNotTreatNumericPhoneAsInviteCode() {
        assertThat(CampaignApplicationService.looksLikeGroupInvite("5511988887777")).isFalse();
        assertThat(CampaignApplicationService.looksLikeGroupInvite("+55 11 98888-7777")).isFalse();
        assertThat(CampaignApplicationService.looksLikeGroupInvite("120363044918273645@g.us")).isFalse();
        assertThat(CampaignApplicationService.looksLikeGroupInvite("https://chat.whatsapp.com/H7hsAZfXNJA00A0WUDADmr?s=sh&p=a&iam=2")).isTrue();
        assertThat(CampaignApplicationService.looksLikeGroupInvite("H7hsAZfXNJA00A0WUDADmr")).isTrue();
    }

    @Test
    @DisplayName("Deve regenerar publicSlug automaticamente caso ocorra colisão no repositório")
    void shouldRegenerateSlugOnCollision() {
        Campaign existing = Campaign.create("outro@gmail.com", "Strahd", "120363999@g.us", NOW);
        when(campaignRepositoryPort.findByPublicSlug(anyString()))
                .thenReturn(Optional.of(existing))
                .thenReturn(Optional.empty());
        when(campaignRepositoryPort.save(any(Campaign.class))).thenAnswer(inv -> inv.getArgument(0));

        Campaign created = service.createCampaign(new CreateCampaignCommand(
                "narrador@gmail.com",
                "Strahd",
                "120363111@g.us"
        ));

        assertThat(created.publicSlug().value()).startsWith("strahd-");
        verify(campaignRepositoryPort, times(2)).findByPublicSlug(anyString());
    }

    @Test
    @DisplayName("Deve listar campanhas do narrador ordenadas da mais recente para a mais antiga")
    void shouldListNarratorCampaignsSortedByNewestFirst() {
        Campaign older = Campaign.restore(
                "c1", "narrador@gmail.com", "Antiga", CampaignSlug.of("antiga-1111"), "111@g.us",
                NOW.minusSeconds(3600)
        );
        Campaign newer = Campaign.restore(
                "c2", "narrador@gmail.com", "Nova", CampaignSlug.of("nova-2222"), "222@g.us",
                NOW
        );
        when(campaignRepositoryPort.findByNarratorEmail("narrador@gmail.com")).thenReturn(List.of(older, newer));

        List<Campaign> result = service.listByNarrator("  NARRADOR@gmail.com ");

        assertThat(result).extracting(Campaign::id).containsExactly("c2", "c1");
    }

    @Test
    @DisplayName("Deve lançar UnauthorizedCampaignAccessException ou ResourceNotFoundException em getCampaignForNarrator")
    void shouldEnforceExistenceAndOwnershipInGetCampaign() {
        Campaign campaign = Campaign.restore(
                "c1", "dono@gmail.com", "Mesa", CampaignSlug.of("mesa-1111"), "111@g.us", NOW
        );
        when(campaignRepositoryPort.findById("c1")).thenReturn(Optional.of(campaign));
        when(campaignRepositoryPort.findById("inexistente")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getCampaignForNarrator("c1", "intruso@gmail.com"))
                .isInstanceOf(UnauthorizedCampaignAccessException.class);

        assertThatThrownBy(() -> service.getCampaignForNarrator("inexistente", "dono@gmail.com"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("Deve atualizar nome e destino da campanha resolvendo link de convite para @g.us e preservando publicSlug")
    void shouldUpdateCampaignResolvingInviteAndPreservingSlug() {
        Campaign existing = Campaign.restore(
                "c1", "dono@gmail.com", "Mesa Original", CampaignSlug.of("mesa-original-1111"), "111@g.us", NOW
        );
        String inviteUrl = "https://chat.whatsapp.com/UpdateCode123456";
        when(campaignRepositoryPort.findById("c1")).thenReturn(Optional.of(existing));
        when(resolveWhatsappGroupInviteUseCase.resolveGroupInvite(inviteUrl))
                .thenReturn(new WhatsappGroupInviteResolution("120363777888999@g.us", "Grupo Novo", "UpdateCode123456", true));
        when(campaignRepositoryPort.save(any(Campaign.class))).thenAnswer(inv -> inv.getArgument(0));

        Campaign updated = service.updateCampaign(new br.com.criticando.application.port.in.ManageCampaignUseCase.UpdateCampaignCommand(
                "c1",
                "dono@gmail.com",
                "Mesa Atualizada",
                inviteUrl
        ));

        assertThat(updated.id()).isEqualTo("c1");
        assertThat(updated.name()).isEqualTo("Mesa Atualizada");
        assertThat(updated.publicSlug()).isEqualTo(existing.publicSlug());
        assertThat(updated.whatsappTarget()).isEqualTo("120363777888999@g.us");
        verify(campaignRepositoryPort).save(updated);
    }

    @Test
    @DisplayName("Deve excluir campanha removendo conquistas exclusivas e troféus associados após validar propriedade")
    void shouldDeleteCampaignAndCascadeAssociatedRecords() {
        br.com.criticando.application.port.out.AchievementRepositoryPort achievementRepo =
                org.mockito.Mockito.mock(br.com.criticando.application.port.out.AchievementRepositoryPort.class);
        br.com.criticando.application.port.out.TrophyRepositoryPort trophyRepo =
                org.mockito.Mockito.mock(br.com.criticando.application.port.out.TrophyRepositoryPort.class);
        CampaignApplicationService fullService = new CampaignApplicationService(
                campaignRepositoryPort,
                resolveWhatsappGroupInviteUseCase,
                achievementRepo,
                trophyRepo,
                Clock.fixed(NOW, ZoneOffset.UTC)
        );

        Campaign existing = Campaign.restore(
                "c1", "dono@gmail.com", "Mesa", CampaignSlug.of("mesa-1111"), "111@g.us", NOW
        );
        br.com.criticando.domain.model.Achievement customAchievement = br.com.criticando.domain.model.Achievement.createForCampaign(
                "ach-1", "c1", "Custom", "Desc", "https://orig.png", "https://sticker.webp", "dono@gmail.com"
        );
        when(campaignRepositoryPort.findById("c1")).thenReturn(Optional.of(existing));
        when(achievementRepo.findByScope("campaign:c1")).thenReturn(List.of(customAchievement));

        assertThatThrownBy(() -> fullService.deleteCampaign("c1", "intruso@gmail.com"))
                .isInstanceOf(UnauthorizedCampaignAccessException.class);
        verify(campaignRepositoryPort, never()).delete(any());

        fullService.deleteCampaign("c1", "dono@gmail.com");

        verify(achievementRepo).delete(customAchievement);
        verify(trophyRepo).deleteByCampaignId("c1");
        verify(campaignRepositoryPort).delete(existing);
    }
}
