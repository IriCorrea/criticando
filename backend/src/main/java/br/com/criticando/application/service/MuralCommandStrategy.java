package br.com.criticando.application.service;

import br.com.criticando.application.port.in.ProcessWhatsappCommandUseCase.IncomingWhatsappMessage;
import br.com.criticando.application.port.out.TrophyRepositoryPort;
import br.com.criticando.application.port.out.WhatsappGatewayPort;
import br.com.criticando.domain.exception.DomainException;
import br.com.criticando.domain.model.Campaign;
import br.com.criticando.domain.model.Trophy;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

public class MuralCommandStrategy implements WhatsappCommandStrategy {

    public static final String COMMAND_KEY = "!mural";
    private static final int MAX_RECENT_TROPHIES = 5;

    private final TrophyRepositoryPort trophyRepositoryPort;
    private final WhatsappGatewayPort whatsappGatewayPort;
    private final String publicMuralBaseUrl;

    public MuralCommandStrategy(
            TrophyRepositoryPort trophyRepositoryPort,
            WhatsappGatewayPort whatsappGatewayPort,
            String publicMuralBaseUrl
    ) {
        this.trophyRepositoryPort = Objects.requireNonNull(trophyRepositoryPort, "trophyRepositoryPort é obrigatório.");
        this.whatsappGatewayPort = Objects.requireNonNull(whatsappGatewayPort, "whatsappGatewayPort é obrigatório.");
        this.publicMuralBaseUrl = normalizeBaseUrl(publicMuralBaseUrl);
    }

    @Override
    public String commandKey() {
        return COMMAND_KEY;
    }

    @Override
    public String execute(Campaign campaign, IncomingWhatsappMessage message) {
        Objects.requireNonNull(campaign, "campaign é obrigatória.");

        List<Trophy> sortedTrophies = trophyRepositoryPort.findByCampaignId(campaign.id()).stream()
                .sorted(Comparator.comparing(Trophy::awardedAt).reversed())
                .toList();

        String muralLink = "%s/mural/%s".formatted(publicMuralBaseUrl, campaign.publicSlug().value());
        String summaryMessage = buildSummaryMessage(campaign, sortedTrophies, muralLink);

        whatsappGatewayPort.sendTextMessage(campaign.whatsappTarget(), summaryMessage);
        return summaryMessage;
    }

    private static String buildSummaryMessage(Campaign campaign, List<Trophy> trophies, String muralLink) {
        StringBuilder sb = new StringBuilder();
        sb.append("🏰 *Sala de Troféus — ").append(campaign.name()).append("*\n");

        if (trophies.isEmpty()) {
            sb.append("Nenhum troféu foi desbloqueado ainda nesta campanha.\n");
        } else {
            sb.append("Total desbloqueado: *").append(trophies.size()).append("*\n\n");
            sb.append("🔥 *Últimas conquistas:*\n");
            trophies.stream()
                    .limit(MAX_RECENT_TROPHIES)
                    .forEach(trophy -> sb.append("• *")
                            .append(trophy.playerDisplayName())
                            .append("* — ")
                            .append(trophy.achievementTitle())
                            .append('\n'));
        }

        sb.append("\n🔗 *Acesse o mural completo:* ").append(muralLink);
        return sb.toString();
    }

    private static String normalizeBaseUrl(String rawBaseUrl) {
        if (rawBaseUrl == null || rawBaseUrl.isBlank()) {
            throw new DomainException("A URL base do mural público é obrigatória.");
        }
        String trimmed = rawBaseUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }
}
