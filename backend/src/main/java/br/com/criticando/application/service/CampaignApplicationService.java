package br.com.criticando.application.service;

import br.com.criticando.application.port.in.ManageCampaignUseCase;
import br.com.criticando.application.port.in.ResolveWhatsappGroupInviteUseCase;
import br.com.criticando.application.port.out.AchievementRepositoryPort;
import br.com.criticando.application.port.out.CampaignRepositoryPort;
import br.com.criticando.application.port.out.TrophyRepositoryPort;
import br.com.criticando.application.port.out.WhatsappGatewayPort;
import br.com.criticando.domain.exception.DomainException;
import br.com.criticando.domain.exception.ResourceNotFoundException;
import br.com.criticando.domain.model.Achievement;
import br.com.criticando.domain.model.Campaign;
import br.com.criticando.domain.model.CampaignSlug;
import br.com.criticando.domain.model.WhatsappGroupInviteResolution;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class CampaignApplicationService implements ManageCampaignUseCase {

    private static final int MAX_SLUG_GENERATION_ATTEMPTS = 5;
    private static final Pattern DIRECT_JID_PATTERN = Pattern.compile("^([^@\\s]+)@(g\\.us|s\\.whatsapp\\.net)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern GROUP_JID_PATTERN = Pattern.compile("^([^@\\s]+)@(g\\.us)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern PURE_INVITE_CODE_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{10,64}$");
    private static final Pattern CONTAINS_LETTER_PATTERN = Pattern.compile(".*[A-Za-z].*");

    private final CampaignRepositoryPort campaignRepositoryPort;
    private final ResolveWhatsappGroupInviteUseCase resolveWhatsappGroupInviteUseCase;
    private final AchievementRepositoryPort achievementRepositoryPort;
    private final TrophyRepositoryPort trophyRepositoryPort;
    private final Clock clock;

    public CampaignApplicationService(CampaignRepositoryPort campaignRepositoryPort) {
        this(campaignRepositoryPort, (ResolveWhatsappGroupInviteUseCase) null, null, null, Clock.systemUTC());
    }

    public CampaignApplicationService(CampaignRepositoryPort campaignRepositoryPort, Clock clock) {
        this(campaignRepositoryPort, (ResolveWhatsappGroupInviteUseCase) null, null, null, clock);
    }

    public CampaignApplicationService(
            CampaignRepositoryPort campaignRepositoryPort,
            WhatsappGatewayPort whatsappGatewayPort,
            Clock clock
    ) {
        this(
                campaignRepositoryPort,
                whatsappGatewayPort != null ? whatsappGatewayPort::resolveGroupInvite : null,
                null,
                null,
                clock
        );
    }

    public CampaignApplicationService(
            CampaignRepositoryPort campaignRepositoryPort,
            ResolveWhatsappGroupInviteUseCase resolveWhatsappGroupInviteUseCase,
            Clock clock
    ) {
        this(campaignRepositoryPort, resolveWhatsappGroupInviteUseCase, null, null, clock);
    }

    public CampaignApplicationService(
            CampaignRepositoryPort campaignRepositoryPort,
            ResolveWhatsappGroupInviteUseCase resolveWhatsappGroupInviteUseCase,
            AchievementRepositoryPort achievementRepositoryPort,
            TrophyRepositoryPort trophyRepositoryPort,
            Clock clock
    ) {
        this.campaignRepositoryPort = Objects.requireNonNull(campaignRepositoryPort, "campaignRepositoryPort é obrigatório.");
        this.resolveWhatsappGroupInviteUseCase = resolveWhatsappGroupInviteUseCase;
        this.achievementRepositoryPort = achievementRepositoryPort;
        this.trophyRepositoryPort = trophyRepositoryPort;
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

    @Override
    public Campaign updateCampaign(UpdateCampaignCommand command) {
        if (command == null) {
            throw new DomainException("Os dados para atualização da campanha são obrigatórios.");
        }

        Campaign existing = getCampaignForNarrator(command.campaignId(), command.narratorEmail());
        String resolvedTarget = resolveWhatsappTargetIfInvite(command.whatsappTarget());
        Campaign updated = existing.withUpdates(command.name(), resolvedTarget);
        return campaignRepositoryPort.save(updated);
    }

    @Override
    public void deleteCampaign(String campaignId, String narratorEmail) {
        Campaign existing = getCampaignForNarrator(campaignId, narratorEmail);

        if (achievementRepositoryPort != null) {
            List<Achievement> campaignAchievements = achievementRepositoryPort.findByScope(
                    Achievement.campaignScope(existing.id())
            );
            for (Achievement achievement : campaignAchievements) {
                achievementRepositoryPort.delete(achievement);
            }
        }

        if (trophyRepositoryPort != null) {
            trophyRepositoryPort.deleteByCampaignId(existing.id());
        }

        campaignRepositoryPort.delete(existing);
    }

    private String resolveWhatsappTargetIfInvite(String rawTarget) {
        if (rawTarget == null || rawTarget.isBlank()) {
            return rawTarget;
        }
        String trimmed = rawTarget.trim();

        Matcher directJidMatcher = DIRECT_JID_PATTERN.matcher(trimmed);
        if (directJidMatcher.matches()) {
            return directJidMatcher.group(1) + "@" + directJidMatcher.group(2).toLowerCase(Locale.ROOT);
        }

        if (!looksLikeGroupInvite(trimmed)) {
            return trimmed;
        }

        if (resolveWhatsappGroupInviteUseCase == null) {
            throw new DomainException(
                    "Não foi possível resolver o link de convite do grupo porque a resolução de convites do WhatsApp não está configurada."
            );
        }

        WhatsappGroupInviteResolution resolution = resolveWhatsappGroupInviteUseCase.resolveGroupInvite(trimmed);
        if (resolution == null || resolution.groupJid() == null || resolution.groupJid().isBlank()) {
            throw new DomainException(
                    "Não foi possível resolver o convite do WhatsApp para um JID de grupo (@g.us) válido. A campanha não foi salva."
            );
        }

        String resolvedJid = resolution.groupJid().trim();
        Matcher groupJidMatcher = GROUP_JID_PATTERN.matcher(resolvedJid);
        if (!groupJidMatcher.matches()) {
            throw new DomainException(
                    "O convite informado não retornou um JID de grupo válido (@g.us): '%s'. A campanha não foi salva."
                            .formatted(resolvedJid)
            );
        }

        return groupJidMatcher.group(1) + "@g.us";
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
                || lower.contains("chat.whatsapp.com")
                || lower.contains("://")
                || trimmedTarget.contains("/")) {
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
