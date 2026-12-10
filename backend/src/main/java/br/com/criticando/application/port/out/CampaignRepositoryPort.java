package br.com.criticando.application.port.out;

import br.com.criticando.domain.model.Campaign;

import java.util.List;
import java.util.Optional;

public interface CampaignRepositoryPort {

    Campaign save(Campaign campaign);

    Optional<Campaign> findById(String campaignId);

    List<Campaign> findByNarratorEmail(String narratorEmail);

    Optional<Campaign> findByPublicSlug(String publicSlug);

    Optional<Campaign> findByWhatsappTarget(String whatsappTarget);

    void delete(Campaign campaign);
}
