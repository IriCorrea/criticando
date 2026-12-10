package br.com.criticando.infrastructure.adapter.out.persistence;

import br.com.criticando.application.port.out.CampaignRepositoryPort;
import br.com.criticando.domain.model.Campaign;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public class InMemoryCampaignRepositoryAdapter implements CampaignRepositoryPort {

    private final Map<String, Campaign> storage = new ConcurrentHashMap<>();

    @Override
    public Campaign save(Campaign campaign) {
        storage.put(campaign.id(), campaign);
        return campaign;
    }

    @Override
    public Optional<Campaign> findById(String campaignId) {
        return Optional.ofNullable(storage.get(campaignId));
    }

    @Override
    public List<Campaign> findByNarratorEmail(String narratorEmail) {
        return storage.values().stream()
                .filter(c -> c.narratorEmail().equalsIgnoreCase(narratorEmail))
                .toList();
    }

    @Override
    public Optional<Campaign> findByPublicSlug(String publicSlug) {
        return storage.values().stream()
                .filter(c -> c.publicSlug().value().equals(publicSlug))
                .findFirst();
    }

    @Override
    public Optional<Campaign> findByWhatsappTarget(String whatsappTarget) {
        return storage.values().stream()
                .filter(c -> c.whatsappTarget().equals(whatsappTarget))
                .findFirst();
    }

    @Override
    public void delete(Campaign campaign) {
        if (campaign != null) {
            storage.remove(campaign.id());
        }
    }
}
