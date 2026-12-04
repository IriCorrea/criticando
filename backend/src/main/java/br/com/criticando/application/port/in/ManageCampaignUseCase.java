package br.com.criticando.application.port.in;

import br.com.criticando.domain.model.Campaign;

import java.util.List;

public interface ManageCampaignUseCase {

    Campaign createCampaign(CreateCampaignCommand command);

    List<Campaign> listByNarrator(String narratorEmail);

    Campaign getCampaignForNarrator(String campaignId, String narratorEmail);

    record CreateCampaignCommand(
            String narratorEmail,
            String name,
            String whatsappTarget
    ) {
    }
}
