package br.com.criticando.application.port.in;

import br.com.criticando.domain.model.Achievement;

import java.util.List;

public interface ManageAchievementUseCase {

    List<Achievement> listAvailableForCampaign(String campaignId, String narratorEmail);

    Achievement createCustomAchievement(CreateAchievementCommand command);

    Achievement updateAchievement(UpdateAchievementCommand command);

    record CreateAchievementCommand(
            String campaignId,
            String narratorEmail,
            String title,
            String description,
            byte[] imageBytes,
            String contentType,
            String originalFilename
    ) {
    }

    record UpdateAchievementCommand(
            String campaignId,
            String achievementId,
            String narratorEmail,
            String title,
            String description,
            byte[] imageBytes,
            String contentType,
            String originalFilename
    ) {
    }
}
