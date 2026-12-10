package br.com.criticando.application.service;

import br.com.criticando.application.port.in.ManageCampaignUseCase;
import br.com.criticando.application.port.out.CampaignRepositoryPort;
import br.com.criticando.application.port.out.WhatsappGatewayPort;
import br.com.criticando.domain.exception.DomainException;
import br.com.criticando.domain.exception.ResourceNotFoundException;
import br.com.criticando.domain.model.Campaign;
import br.com.criticando.domain.model.CampaignSlug;
import br.com.criticando.domain.model.WhatsappGroupInviteResolution;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

public class CampaignApplicationService implements ManageCampaignUseCase {

    private static final int MAX_SLUG_GENERATION_ATTEMPTS = 5;
    private static final Pattern PURE_INVITE_CODE_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{10,64}$");
    private static final Pattern CONTAINS_LETTER_PATTERN = Pattern.compile(".*[A-Za-z].*");

    private final CampaignRepositoryPort campaignRepositoryPort;
    private final WhatsappGatewayPort whatsappGatewayPort;
    private final Clock clock;

    public CampaignApplicationService(CampaignRepositoryPort campaignRepositoryPort) {
        this(campaignRepositoryPort, null, Clock.systemUTC());
    }

    public CampaignApplicationService(CampaignRepositoryPort campaignRepositoryPort, Clock clock) {
        this(campaignRepositoryPort, null, clock);
    }

    public CampaignApplicationService(
            CampaignRepositoryPort campaignRepositoryPort,
            WhatsappGatewayPort whatsappGatewayPort,
            Clock clock
    ) {
        this.campaignRepositoryPort = Objects.requireNonNull(campaignRepositoryPort, "campaignRepositoryPort é obrigatório.");
        this.whatsappGatewayPort = whatsappGatewayPort;
        this.clock = Objects.requireNonNull(clock, "clock é obrigatório.");
    }

    @Override
    public Campaign createCampaign(CreateCampaignCommand command) {
        if (command == null) {
            throw new DomainException("Os dados para criação da campanha são obrigatórios.");
        }

        String resolvedTarget = resolveWhatsappTargetIfInvite(command.whatsappTarget());

        Instant now = Instant.now(clock);
        Campaign candidate = Campaign.create(
                command.narratorEmail(),
                command.name(),
                resolvedTarget,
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

    private String resolveWhatsappTargetIfInvite(String rawTarget) {
        if (rawTarget == null || rawTarget.isBlank()) {
            return rawTarget;
        }
        String trimmed = rawTarget.trim();
        if (!looksLikeGroupInvite(trimmed)) {
            return trimmed;
        }
        if (whatsappGatewayPort == null) {
            throw new DomainException(
                    "Não foi possível resolver o link de convite do grupo porque o gateway do WhatsApp não está configurado."
            );
        }
        WhatsappGroupInviteResolution resolution = whatsappGatewayPort.resolveGroupInvite(trimmed);
        return resolution.groupJid();
    }

    static boolean looksLikeGroupInvite(String trimmedTarget) {
        if (trimmedTarget == null || trimmedTarget.isBlank()) {
            return false;
        }
        if (trimmedTarget.contains("@")) {
            return false;
        }
        String lower = trimmedTarget.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://")
                || lower.startsWith("https://")
                || lower.contains("chat.whatsapp.com")) {
            return true;
        }
        return PURE_INVITE_CODE_PATTERN.matcher(trimmedTarget).matches()
                && CONTAINS_LETTER_PATTERN.matcher(trimmedTarget).matches();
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
