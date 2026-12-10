package br.com.criticando.application.port.out;

import br.com.criticando.domain.model.Achievement;

import java.util.List;
import java.util.Optional;

public interface AchievementRepositoryPort {

    Achievement save(Achievement achievement);

    Optional<Achievement> findById(String achievementId);

    List<Achievement> findByScope(String scope);

    void delete(Achievement achievement);
}
