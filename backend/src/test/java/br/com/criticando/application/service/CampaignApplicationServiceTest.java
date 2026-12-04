package br.com.criticando.application.service;

import br.com.criticando.application.port.in.ManageCampaignUseCase.CreateCampaignCommand;
import br.com.criticando.application.port.out.CampaignRepositoryPort;
import br.com.criticando.domain.exception.ResourceNotFoundException;
import br.com.criticando.domain.exception.UnauthorizedCampaignAccessException;
import br.com.criticando.domain.model.Campaign;
import br.com.criticando.domain.model.CampaignSlug;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CampaignApplicationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-04T20:00:00Z");

    @Mock
    private CampaignRepositoryPort campaignRepositoryPort;

    private CampaignApplicationService service;

    @BeforeEach
    void setUp() {
        service = new CampaignApplicationService(campaignRepositoryPort, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("Deve criar campanha normalizando e-mail do narrador e gerando publicSlug único")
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
}
