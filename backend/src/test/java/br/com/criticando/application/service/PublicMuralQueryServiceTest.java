package br.com.criticando.application.service;

import br.com.criticando.application.port.in.QueryPublicMuralUseCase.PublicMuralView;
import br.com.criticando.application.port.out.CampaignRepositoryPort;
import br.com.criticando.application.port.out.TrophyRepositoryPort;
import br.com.criticando.domain.exception.ResourceNotFoundException;
import br.com.criticando.domain.model.Achievement;
import br.com.criticando.domain.model.Campaign;
import br.com.criticando.domain.model.CampaignSlug;
import br.com.criticando.domain.model.PlayerName;
import br.com.criticando.domain.model.Trophy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PublicMuralQueryServiceTest {

    private static final Instant T1 = Instant.parse("2026-12-04T19:00:00Z");
    private static final Instant T2 = Instant.parse("2026-12-04T20:00:00Z");
    private static final Instant T3 = Instant.parse("2026-12-04T21:00:00Z");

    @Mock
    private CampaignRepositoryPort campaignRepositoryPort;

    @Mock
    private TrophyRepositoryPort trophyRepositoryPort;

    private PublicMuralQueryService service;
    private Campaign campaign;

    @BeforeEach
    void setUp() {
        service = new PublicMuralQueryService(campaignRepositoryPort, trophyRepositoryPort);
        campaign = Campaign.restore(
                "camp123",
                "narrador@gmail.com",
                "A Maldição de Strahd",
                CampaignSlug.of("a-maldicao-de-strahd-9f3a"),
                "120363044918273645@g.us",
                T1
        );
    }

    @Test
    @DisplayName("Deve retornar troféus desbloqueados ordenados do mais recente e lista distinta de jogadores")
    void shouldReturnUnlockedTrophiesSortedAndDistinctPlayers() {
        Achievement ach1 = Achievement.restore("a1", "GLOBAL", "Crítico!", "20 natural", "https://img/1.png", "https://img/1.webp", "SYSTEM");
        Achievement ach2 = Achievement.restore("a2", "GLOBAL", " Sobrevivente ", "1 de PV", "https://img/2.png", "https://img/2.webp", "SYSTEM");

        Trophy first = Trophy.award(campaign, ach1, PlayerName.of("Éowyn"), "narrador@gmail.com", T1);
        Trophy second = Trophy.award(campaign, ach1, PlayerName.of("Aragorn"), "narrador@gmail.com", T2);
        Trophy third = Trophy.award(campaign, ach2, PlayerName.of("eowyn"), "narrador@gmail.com", T3);

        when(campaignRepositoryPort.findByPublicSlug("a-maldicao-de-strahd-9f3a")).thenReturn(Optional.of(campaign));
        when(trophyRepositoryPort.findByCampaignId("camp123")).thenReturn(List.of(first, second, third));

        PublicMuralView muralWithoutFilter = service.getByPublicSlug("a-maldicao-de-strahd-9f3a", Optional.empty());

        assertThat(muralWithoutFilter.campaignName()).isEqualTo("A Maldição de Strahd");
        assertThat(muralWithoutFilter.totalUnlocked()).isEqualTo(3);
        assertThat(muralWithoutFilter.players()).hasSize(2);
        assertThat(muralWithoutFilter.trophies()).containsExactly(third, second, first);

        PublicMuralView muralFilteredByPlayer = service.getByPublicSlug(
                "a-maldicao-de-strahd-9f3a",
                Optional.of("  ÉOWYN ")
        );

        assertThat(muralFilteredByPlayer.totalUnlocked()).isEqualTo(2);
        assertThat(muralFilteredByPlayer.trophies()).containsExactly(third, first);
        assertThat(muralFilteredByPlayer.players()).hasSize(2);
    }

    @Test
    @DisplayName("Deve lançar ResourceNotFoundException quando publicSlug não existir")
    void shouldThrowResourceNotFoundForUnknownPublicSlug() {
        when(campaignRepositoryPort.findByPublicSlug("slug-inexistente-1234")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getByPublicSlug("slug-inexistente-1234", Optional.empty()))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
