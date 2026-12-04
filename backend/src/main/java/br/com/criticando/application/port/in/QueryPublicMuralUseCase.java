package br.com.criticando.application.port.in;

import br.com.criticando.domain.model.Trophy;

import java.util.List;
import java.util.Optional;

public interface QueryPublicMuralUseCase {

    PublicMuralView getByPublicSlug(String publicSlug, Optional<String> playerFilter);

    record PublicMuralView(
            String campaignName,
            String publicSlug,
            int totalUnlocked,
            List<String> players,
            List<Trophy> trophies
    ) {
    }
}
