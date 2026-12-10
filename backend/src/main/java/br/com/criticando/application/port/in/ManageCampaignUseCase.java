package br.com.criticando.application.port.in;

import br.com.criticando.domain.model.Campaign;

import java.util.List;

public interface ManageCampaignUseCase {

    Campaign createCampaign(CreateCampaignCommand command);

    Campaign updateCampaign(UpdateCampaignCommand command);

    void deleteCampaign(String campaignId, String narratorEmail);

    List<Campaign> listByNarrator(String narratorEmail);

    Campaign getCampaignForNarrator(String campaignId, String narratorEmail);

    record CreateCampaignCommand(
            String narratorEmail,
            String name,
            String whatsappTarget
    ) {
    }

    record UpdateCampaignCommand(
            String campaignId,
            String narratorEmail,
            String name,
            String whatsappTarget
    ) {
    }
}
