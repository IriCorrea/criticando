package br.com.criticando.application.service;

import br.com.criticando.application.port.in.ProcessWhatsappCommandUseCase;
import br.com.criticando.application.port.out.CampaignRepositoryPort;
import br.com.criticando.domain.exception.DomainException;
import br.com.criticando.domain.model.Campaign;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public class WhatsappCommandApplicationService implements ProcessWhatsappCommandUseCase {

    private static final String COMMAND_PREFIX = "!";

    private final CampaignRepositoryPort campaignRepositoryPort;
    private final Map<String, WhatsappCommandStrategy> strategiesByKey;

    public WhatsappCommandApplicationService(
            CampaignRepositoryPort campaignRepositoryPort,
            List<WhatsappCommandStrategy> strategies
    ) {
        this.campaignRepositoryPort = Objects.requireNonNull(campaignRepositoryPort, "campaignRepositoryPort é obrigatório.");
        Objects.requireNonNull(strategies, "strategies é obrigatório.");

        Map<String, WhatsappCommandStrategy> map = new LinkedHashMap<>();
        for (WhatsappCommandStrategy strategy : strategies) {
            if (strategy == null || strategy.commandKey() == null || strategy.commandKey().isBlank()) {
                throw new DomainException("Estratégia de comando do WhatsApp inválida.");
            }
            String key = strategy.commandKey().trim().toLowerCase(Locale.ROOT);
            if (!key.startsWith(COMMAND_PREFIX)) {
                throw new DomainException(
                        "Todo comando do WhatsApp deve iniciar com '!': recebido '%s'.".formatted(key)
                );
            }
            map.put(key, strategy);
        }
        this.strategiesByKey = Map.copyOf(map);
    }

    @Override
    public WhatsappCommandResult processIncomingMessage(IncomingWhatsappMessage message) {
        if (message == null) {
            return WhatsappCommandResult.ignored("Payload de mensagem ausente.");
        }
        if (message.fromMe()) {
            return WhatsappCommandResult.ignored("Mensagem enviada pelo próprio bot ignorada.");
        }
        if (message.chatId() == null || message.chatId().isBlank()) {
            return WhatsappCommandResult.ignored("Identificador do chat ausente.");
        }
        if (message.text() == null || message.text().isBlank()) {
            return WhatsappCommandResult.ignored("Mensagem sem conteúdo textual.");
        }

        String trimmedText = message.text().trim();
        if (!trimmedText.startsWith(COMMAND_PREFIX)) {
            return WhatsappCommandResult.ignored("Mensagem não representa um comando.");
        }

        String commandToken = extractCommandToken(trimmedText);
        WhatsappCommandStrategy strategy = strategiesByKey.get(commandToken);
        if (strategy == null) {
            return WhatsappCommandResult.ignored("Comando não suportado: " + commandToken);
        }

        Optional<Campaign> maybeCampaign = campaignRepositoryPort.findByWhatsappTarget(message.chatId().trim());
        if (maybeCampaign.isEmpty()) {
            return WhatsappCommandResult.ignored("Nenhuma campanha associada ao destino do WhatsApp informado.");
        }

        String summary = strategy.execute(maybeCampaign.get(), message);
        return WhatsappCommandResult.executed(strategy.commandKey(), summary);
    }

    private static String extractCommandToken(String trimmedText) {
        int spaceIdx = trimmedText.indexOf(' ');
        String firstWord = spaceIdx >= 0 ? trimmedText.substring(0, spaceIdx) : trimmedText;
        return firstWord.toLowerCase(Locale.ROOT);
    }
}
