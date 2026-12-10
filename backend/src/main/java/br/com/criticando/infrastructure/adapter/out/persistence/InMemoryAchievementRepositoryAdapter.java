package br.com.criticando.infrastructure.adapter.out.persistence;

import br.com.criticando.application.port.out.AchievementRepositoryPort;
import br.com.criticando.domain.model.Achievement;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public class InMemoryAchievementRepositoryAdapter implements AchievementRepositoryPort {

    private final Map<String, Achievement> storage = new ConcurrentHashMap<>();

    @Override
    public Achievement save(Achievement achievement) {
        storage.put(achievement.id(), achievement);
        return achievement;
    }

    @Override
    public Optional<Achievement> findById(String achievementId) {
        return Optional.ofNullable(storage.get(achievementId));
    }

    @Override
    public List<Achievement> findByScope(String scope) {
        return storage.values().stream()
                .filter(a -> a.scope().equals(scope))
                .toList();
    }

    @Override
    public void delete(Achievement achievement) {
        if (achievement != null) {
            storage.remove(achievement.id());
        }
    }
}
