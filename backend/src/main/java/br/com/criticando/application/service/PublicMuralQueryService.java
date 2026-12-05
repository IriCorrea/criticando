package br.com.criticando.application.service;

import br.com.criticando.application.port.in.QueryPublicMuralUseCase;
import br.com.criticando.application.port.out.CampaignRepositoryPort;
import br.com.criticando.application.port.out.TrophyRepositoryPort;
import br.com.criticando.domain.exception.ResourceNotFoundException;
import br.com.criticando.domain.model.Campaign;
import br.com.criticando.domain.model.CampaignSlug;
import br.com.criticando.domain.model.PlayerName;
import br.com.criticando.domain.model.Trophy;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public class PublicMuralQueryService implements QueryPublicMuralUseCase {

    private final CampaignRepositoryPort campaignRepositoryPort;
    private final TrophyRepositoryPort trophyRepositoryPort;

    public PublicMuralQueryService(
            CampaignRepositoryPort campaignRepositoryPort,
            TrophyRepositoryPort trophyRepositoryPort
    ) {
        this.campaignRepositoryPort = Objects.requireNonNull(campaignRepositoryPort, "campaignRepositoryPort é obrigatório.");
        this.trophyRepositoryPort = Objects.requireNonNull(trophyRepositoryPort, "trophyRepositoryPort é obrigatório.");
    }

    @Override
    public PublicMuralView getByPublicSlug(String publicSlug, Optional<String> playerFilter) {
        CampaignSlug validatedSlug = CampaignSlug.of(publicSlug);
        Campaign campaign = campaignRepositoryPort.findByPublicSlug(validatedSlug.value())
                .orElseThrow(() -> new ResourceNotFoundException("Mural da campanha", validatedSlug.value()));

        List<Trophy> sortedUnlockedTrophies = trophyRepositoryPort.findByCampaignId(campaign.id()).stream()
                .sorted(Comparator.comparing(Trophy::awardedAt).reversed())
                .toList();

        List<String> distinctPlayers = extractDistinctPlayerDisplayNames(sortedUnlockedTrophies);

        Optional<String> normalizedFilter = (playerFilter == null ? Optional.<String>empty() : playerFilter)
                .map(String::trim)
                .filter(filter -> !filter.isEmpty())
                .map(PlayerName::normalizeQueryFilter);

        List<Trophy> visibleTrophies = normalizedFilter
                .map(filterKey -> sortedUnlockedTrophies.stream()
                        .filter(trophy -> trophy.playerNormalizedKey().equals(filterKey))
                        .toList())
                .orElse(sortedUnlockedTrophies);

        return new PublicMuralView(
                campaign.name(),
                campaign.publicSlug().value(),
                visibleTrophies.size(),
                distinctPlayers,
                visibleTrophies
        );
    }

    private static List<String> extractDistinctPlayerDisplayNames(List<Trophy> trophies) {
        Map<String, String> byNormalizedKey = new LinkedHashMap<>();
        for (Trophy trophy : trophies) {
            byNormalizedKey.putIfAbsent(trophy.playerNormalizedKey(), trophy.playerDisplayName());
        }
        return List.copyOf(byNormalizedKey.values());
    }
}
