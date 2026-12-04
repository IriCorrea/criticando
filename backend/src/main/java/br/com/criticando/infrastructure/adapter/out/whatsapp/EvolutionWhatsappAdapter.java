package br.com.criticando.infrastructure.adapter.out.whatsapp;

import br.com.criticando.application.port.out.WhatsappGatewayPort;
import br.com.criticando.domain.exception.DomainException;
import br.com.criticando.infrastructure.config.CriticandoProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Map;
import java.util.Objects;

@Component("rawWhatsappGatewayAdapter")
public class EvolutionWhatsappAdapter implements WhatsappGatewayPort {

    public static final String API_KEY_HEADER = "X-Api-Key";
    public static final String EVOLUTION_API_KEY_HEADER = "apikey";

    private final RestClient restClient;
    private final String apiKey;

    @Autowired
    public EvolutionWhatsappAdapter(CriticandoProperties properties) {
        this(RestClient.builder(), properties);
    }

    public EvolutionWhatsappAdapter(RestClient.Builder restClientBuilder, CriticandoProperties properties) {
        Objects.requireNonNull(restClientBuilder, "restClientBuilder é obrigatório.");
        Objects.requireNonNull(properties, "properties é obrigatório.");
        String baseUrl = normalizeBaseUrl(properties.whatsapp() != null ? properties.whatsapp().gatewayUrl() : null);
        this.apiKey = properties.whatsapp() != null && properties.whatsapp().apiKey() != null
                ? properties.whatsapp().apiKey().trim()
                : "";
        this.restClient = restClientBuilder
                .baseUrl(baseUrl)
                .build();
    }

    @Override
    public void sendSticker(String whatsappTarget, String stickerWebpUrl) {
        if (whatsappTarget == null || whatsappTarget.isBlank()) {
            throw new DomainException("O destino do WhatsApp é obrigatório para envio de figurinha.");
        }
        if (stickerWebpUrl == null || stickerWebpUrl.isBlank()) {
            throw new DomainException("A URL da figurinha WebP é obrigatória para envio no WhatsApp.");
        }

        Map<String, String> payload = Map.of(
                "to", whatsappTarget.trim(),
                "number", whatsappTarget.trim(),
                "stickerUrl", stickerWebpUrl.trim(),
                "sticker", stickerWebpUrl.trim()
        );

        postJson("/api/messages/sticker", payload, "figurinha WebP");
    }

    @Override
    public void sendTextMessage(String whatsappTarget, String message) {
        if (whatsappTarget == null || whatsappTarget.isBlank()) {
            throw new DomainException("O destino do WhatsApp é obrigatório para envio de mensagem.");
        }
        if (message == null || message.isBlank()) {
            throw new DomainException("O texto da mensagem é obrigatório para envio no WhatsApp.");
        }

        Map<String, String> payload = Map.of(
                "to", whatsappTarget.trim(),
                "number", whatsappTarget.trim(),
                "text", message
        );

        postJson("/api/messages/text", payload, "mensagem de texto");
    }

    private void postJson(String uri, Object payload, String description) {
        try {
            restClient.post()
                    .uri(uri)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header(API_KEY_HEADER, apiKey)
                    .header(EVOLUTION_API_KEY_HEADER, apiKey)
                    .body(payload)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException ex) {
            throw new DomainException("Falha ao enviar %s pelo gateway do WhatsApp.".formatted(description), ex);
        }
    }

    private static String normalizeBaseUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new IllegalArgumentException("WHATSAPP_GATEWAY_URL deve estar configurado.");
        }
        String trimmed = rawUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }
}
