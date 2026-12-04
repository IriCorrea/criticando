package br.com.criticando.application.service;

import br.com.criticando.application.port.in.ManageCampaignUseCase;
import br.com.criticando.application.port.out.CampaignRepositoryPort;
import br.com.criticando.domain.exception.DomainException;
import br.com.criticando.domain.exception.ResourceNotFoundException;
import br.com.criticando.domain.model.Campaign;
import br.com.criticando.domain.model.CampaignSlug;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

public class CampaignApplicationService implements ManageCampaignUseCase {

    private static final int MAX_SLUG_GENERATION_ATTEMPTS = 5;

    private final CampaignRepositoryPort campaignRepositoryPort;
    private final Clock clock;

    public CampaignApplicationService(CampaignRepositoryPort campaignRepositoryPort) {
        this(campaignRepositoryPort, Clock.systemUTC());
    }

    public CampaignApplicationService(CampaignRepositoryPort campaignRepositoryPort, Clock clock) {
        this.campaignRepositoryPort = Objects.requireNonNull(campaignRepositoryPort, "campaignRepositoryPort é obrigatório.");
        this.clock = Objects.requireNonNull(clock, "clock é obrigatório.");
    }

    @Override
    public Campaign createCampaign(CreateCampaignCommand command) {
        if (command == null) {
            throw new DomainException("Os dados para criação da campanha são obrigatórios.");
        }

        Instant now = Instant.now(clock);
        Campaign candidate = Campaign.create(
                command.narratorEmail(),
                command.name(),
                command.whatsappTarget(),
                now
        );

        int attempts = 1;
        while (campaignRepositoryPort.findByPublicSlug(candidate.publicSlug().value()).isPresent()) {
            if (attempts >= MAX_SLUG_GENERATION_ATTEMPTS) {
                throw new DomainException("Não foi possível gerar um slug público único para a campanha.");
            }
            candidate = Campaign.restore(
                    candidate.id(),
                    candidate.narratorEmail(),
                    candidate.name(),
                    CampaignSlug.generate(candidate.name()),
                    candidate.whatsappTarget(),
                    now
            );
            attempts++;
        }

        return campaignRepositoryPort.save(candidate);
    }

    @Override
    public List<Campaign> listByNarrator(String narratorEmail) {
        String normalizedEmail = Campaign.normalizeEmail(narratorEmail);
        return campaignRepositoryPort.findByNarratorEmail(normalizedEmail).stream()
                .sorted(Comparator.comparing(Campaign::createdAt).reversed())
                .toList();
    }

    @Override
    public Campaign getCampaignForNarrator(String campaignId, String narratorEmail) {
        if (campaignId == null || campaignId.isBlank()) {
            throw new DomainException("O identificador da campanha é obrigatório.");
        }
        Campaign campaign = campaignRepositoryPort.findById(campaignId.trim())
                .orElseThrow(() -> new ResourceNotFoundException("Campanha", campaignId.trim()));
        campaign.assertOwnedBy(narratorEmail);
        return campaign;
    }
}
