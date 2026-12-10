package br.com.criticando.infrastructure.adapter.out.persistence;

import br.com.criticando.application.port.out.TrophyRepositoryPort;
import br.com.criticando.domain.exception.TrophyAlreadyAwardedException;
import br.com.criticando.domain.model.Trophy;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class InMemoryTrophyRepositoryAdapter implements TrophyRepositoryPort {

    private final Map<String, Trophy> storage = new ConcurrentHashMap<>();

    @Override
    public boolean existsById(String trophyId) {
        return storage.containsKey(trophyId);
    }

    @Override
    public Trophy save(Trophy trophy) {
        Trophy existing = storage.putIfAbsent(trophy.id(), trophy);
        if (existing != null) {
            throw new TrophyAlreadyAwardedException(
                    trophy.id(),
                    trophy.campaignId(),
                    trophy.playerDisplayName(),
                    trophy.achievementId()
            );
        }
        return trophy;
    }

    @Override
    public List<Trophy> findByCampaignId(String campaignId) {
        return storage.values().stream()
                .filter(t -> t.campaignId().equals(campaignId))
                .toList();
    }

    @Override
    public void deleteByCampaignId(String campaignId) {
        if (campaignId == null) {
            return;
        }
        storage.entrySet().removeIf(entry -> entry.getValue().campaignId().equals(campaignId));
    }
}
