package br.com.criticando.application.port.in;

import br.com.criticando.domain.model.Trophy;

public interface AwardTrophyUseCase {

    Trophy awardTrophy(AwardTrophyCommand command);

    record AwardTrophyCommand(
            String campaignId,
            String narratorEmail,
            String achievementId,
            String playerName
    ) {
    }
}
