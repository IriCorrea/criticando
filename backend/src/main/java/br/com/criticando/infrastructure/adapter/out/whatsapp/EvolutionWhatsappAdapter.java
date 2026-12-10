package br.com.criticando.infrastructure.adapter.out.whatsapp;

import br.com.criticando.application.port.out.WhatsappGatewayPort;
import br.com.criticando.domain.exception.DomainException;
import br.com.criticando.domain.exception.WhatsappGatewayStateException;
import br.com.criticando.domain.model.WhatsappGroupInviteResolution;
import br.com.criticando.infrastructure.config.CriticandoProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;

@Component("rawWhatsappGatewayAdapter")
public class EvolutionWhatsappAdapter implements WhatsappGatewayPort {

    private static final Logger log = LoggerFactory.getLogger(EvolutionWhatsappAdapter.class);

    public static final String API_KEY_HEADER = "X-Api-Key";
    public static final String EVOLUTION_API_KEY_HEADER = "apikey";
    public static final String GATEWAY_TOKEN_HEADER = "x-gateway-token";

    private final RestClient restClient;
    private final String apiKey;
    private final ObjectMapper objectMapper;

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
        this.objectMapper = new ObjectMapper();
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

    @Override
    public WhatsappGroupInviteResolution resolveGroupInvite(String inviteInput) {
        if (inviteInput == null || inviteInput.isBlank()) {
            throw new DomainException("Informe um link de convite, código do grupo ou JID válido do WhatsApp.");
        }

        Map<String, String> payload = Map.of("invite", inviteInput.trim());

        try {
            return restClient.post()
                    .uri("/api/groups/resolve-invite")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header(API_KEY_HEADER, apiKey)
                    .header(EVOLUTION_API_KEY_HEADER, apiKey)
                    .header(GATEWAY_TOKEN_HEADER, apiKey)
                    .body(payload)
                    .exchange((request, response) -> {
                        int statusCode = response.getStatusCode().value();
                        String body = new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8);

                        if (statusCode >= 200 && statusCode < 300) {
                            return parseGroupResolution(body);
                        }

                        JsonNode errorNode = tryParseJson(body);
                        String errorCode = textOrNull(errorNode, "error");
                        String errorMessage = textOrNull(errorNode, "message");

                        log.warn(
                                "Gateway do WhatsApp respondeu HTTP {} ao resolver convite de grupo (error={}, body={}).",
                                statusCode,
                                errorCode,
                                body
                        );

                        if (statusCode == 409
                                || statusCode == 503
                                || "WHATSAPP_NOT_READY".equalsIgnoreCase(errorCode)
                                || "GROUP_APPROVAL_REQUIRED".equalsIgnoreCase(errorCode)) {
                            throw new WhatsappGatewayStateException(
                                    errorCode != null ? errorCode : "WHATSAPP_NOT_READY",
                                    errorMessage != null
                                            ? errorMessage
                                            : "O gateway do WhatsApp ainda não está pronto para resolver convites de grupo."
                            );
                        }

                        if (statusCode == 400 || statusCode == 404 || statusCode == 410) {
                            throw new DomainException(
                                    errorMessage != null
                                            ? errorMessage
                                            : "Link ou código de convite de grupo inválido ou expirado."
                            );
                        }

                        throw new DomainException(
                                errorMessage != null
                                        ? errorMessage
                                        : "Falha ao resolver convite de grupo no gateway do WhatsApp (HTTP %d).".formatted(statusCode)
                        );
                    });
        } catch (DomainException ex) {
            throw ex;
        } catch (RestClientException ex) {
            log.warn("Erro de comunicação ao chamar /api/groups/resolve-invite no gateway do WhatsApp.", ex);
            throw new DomainException("Falha de comunicação ao resolver convite de grupo no gateway do WhatsApp.", ex);
        }
    }

    private WhatsappGroupInviteResolution parseGroupResolution(String body) {
        JsonNode root = tryParseJson(body);
        if (root == null) {
            throw new DomainException("Resposta inválida do gateway do WhatsApp ao resolver convite de grupo.");
        }
        String groupJid = textOrNull(root, "groupJid");
        if (groupJid == null) {
            throw new DomainException("O gateway do WhatsApp não retornou o JID do grupo resolvido.");
        }
        String subject = textOrNull(root, "subject");
        String inviteCode = textOrNull(root, "inviteCode");
        boolean alreadyMember = root.path("alreadyMember").asBoolean(false);
        return new WhatsappGroupInviteResolution(groupJid, subject, inviteCode, alreadyMember);
    }

    private JsonNode tryParseJson(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(body);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String textOrNull(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return null;
        }
        String value = node.get(field).asText();
        return value == null || value.isBlank() ? null : value.trim();
    }

    private void postJson(String uri, Object payload, String description) {
        try {
            restClient.post()
                    .uri(uri)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header(API_KEY_HEADER, apiKey)
                    .header(EVOLUTION_API_KEY_HEADER, apiKey)
                    .header(GATEWAY_TOKEN_HEADER, apiKey)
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
