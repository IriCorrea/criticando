package br.com.criticando.infrastructure.adapter.out.azure;

import br.com.criticando.application.port.out.GatewayLifecyclePort;
import br.com.criticando.domain.exception.DomainException;
import br.com.criticando.domain.model.GatewayQrState;
import br.com.criticando.domain.model.GatewayStatus;
import br.com.criticando.infrastructure.adapter.out.whatsapp.EvolutionWhatsappAdapter;
import br.com.criticando.infrastructure.config.CriticandoProperties;
import com.azure.core.credential.AccessToken;
import com.azure.core.credential.TokenCredential;
import com.azure.core.credential.TokenRequestContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Objects;

public class AzureContainerAppsLifecycleAdapter implements GatewayLifecyclePort {

    private static final Logger log = LoggerFactory.getLogger(AzureContainerAppsLifecycleAdapter.class);

    private final RestClient armRestClient;
    private final RestClient gatewayRestClient;
    private final TokenCredential tokenCredential;
    private final ObjectMapper objectMapper;
    private final URI containerAppArmUri;
    private final String managementScope;
    private final String whatsappApiKey;

    public AzureContainerAppsLifecycleAdapter(
            RestClient.Builder armRestClientBuilder,
            RestClient.Builder gatewayRestClientBuilder,
            TokenCredential tokenCredential,
            ObjectMapper objectMapper,
            CriticandoProperties properties
    ) {
        Objects.requireNonNull(armRestClientBuilder, "armRestClientBuilder é obrigatório.");
        Objects.requireNonNull(gatewayRestClientBuilder, "gatewayRestClientBuilder é obrigatório.");
        this.tokenCredential = Objects.requireNonNull(tokenCredential, "tokenCredential é obrigatório.");
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper é obrigatório.");
        Objects.requireNonNull(properties, "properties é obrigatório.");

        CriticandoProperties.AzureArm arm = Objects.requireNonNull(
                properties.azureArm(),
                "Configuração criticando.azure-arm é obrigatória."
        );
        this.containerAppArmUri = buildContainerAppArmUri(arm);
        this.managementScope = requireNonBlank(arm.managementScope(), "AZURE_ARM_SCOPE");
        this.whatsappApiKey = properties.whatsapp() != null && properties.whatsapp().apiKey() != null
                ? properties.whatsapp().apiKey().trim()
                : "";

        String gatewayUrl = trimTrailingSlash(
                requireNonBlank(
                        properties.whatsapp() != null ? properties.whatsapp().gatewayUrl() : null,
                        "WHATSAPP_GATEWAY_URL"
                )
        );

        this.armRestClient = armRestClientBuilder.build();
        this.gatewayRestClient = gatewayRestClientBuilder.baseUrl(gatewayUrl).build();
    }

    @Override
    public GatewayStatus wakeGateway() {
        JsonNode currentApp = fetchContainerAppResource();
        int currentMinReplicas = extractMinReplicas(currentApp);
        if (currentMinReplicas < 1) {
            patchMinReplicas(currentApp, 1);
        }
        return probeGatewayStatus();
    }

    @Override
    public GatewayStatus getGatewayStatus() {
        JsonNode currentApp = fetchContainerAppResource();
        int minReplicas = extractMinReplicas(currentApp);
        if (minReplicas <= 0) {
            return GatewayStatus.SLEEPING;
        }
        return probeGatewayStatus();
    }

    @Override
    public GatewayQrState getPairingQr() {
        JsonNode currentApp = fetchContainerAppResource();
        int minReplicas = extractMinReplicas(currentApp);
        if (minReplicas <= 0) {
            return new GatewayQrState(
                    GatewayStatus.SLEEPING,
                    false,
                    false,
                    null,
                    null,
                    null,
                    "Gateway do WhatsApp está dormindo. Acorde-o para gerar o QR Code."
            );
        }

        try {
            return gatewayRestClient.get()
                    .uri("/qr")
                    .header(EvolutionWhatsappAdapter.API_KEY_HEADER, whatsappApiKey)
                    .accept(MediaType.APPLICATION_JSON)
                    .exchange((request, response) -> {
                        int statusCode = response.getStatusCode().value();
                        String rawBody = new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8);

                        if (statusCode == 204 || rawBody.isBlank()) {
                            return new GatewayQrState(
                                    GatewayStatus.STARTING,
                                    false,
                                    false,
                                    null,
                                    null,
                                    null,
                                    "QR Code ainda não disponível. Aguarde a inicialização do gateway."
                            );
                        }

                        JsonNode payload = objectMapper.readTree(rawBody);
                        boolean connected = payload.path("connected").asBoolean(statusCode == 409);
                        String qr = nullableText(payload.path("qr"));
                        String qrDataUrl = nullableText(payload.path("qrDataUrl"));
                        boolean qrAvailable = payload.path("qrAvailable").asBoolean(qr != null || qrDataUrl != null);
                        String rawStatus = payload.path("status").asText("");
                        GatewayStatus mappedStatus = resolveGatewayStatus(rawStatus, connected, qrAvailable);
                        Instant updatedAt = parseOptionalInstant(nullableText(payload.path("updatedAt")));
                        String message = nullableText(payload.path("message"));

                        return new GatewayQrState(
                                mappedStatus,
                                connected,
                                qrAvailable && !connected,
                                connected ? null : qr,
                                connected ? null : qrDataUrl,
                                connected ? null : updatedAt,
                                message
                        );
                    });
        } catch (Exception ex) {
            log.debug("Gateway do WhatsApp ainda não respondeu ao endpoint /qr: {}", ex.getMessage());
            return new GatewayQrState(
                    GatewayStatus.STARTING,
                    false,
                    false,
                    null,
                    null,
                    null,
                    "Gateway do WhatsApp ainda está iniciando. Tente novamente em alguns segundos."
            );
        }
    }

    @Override
    public void sleepGateway() {
        JsonNode currentApp = fetchContainerAppResource();
        int currentMinReplicas = extractMinReplicas(currentApp);
        if (currentMinReplicas > 0) {
            patchMinReplicas(currentApp, 0);
        }
    }

    private JsonNode fetchContainerAppResource() {
        String bearerToken = acquireBearerToken();
        try {
            String responseJson = armRestClient.get()
                    .uri(containerAppArmUri)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(String.class);
            return objectMapper.readTree(responseJson == null ? "{}" : responseJson);
        } catch (Exception ex) {
            throw new DomainException("Falha ao consultar estado do Container App do WhatsApp no Azure ARM.", ex);
        }
    }

    private void patchMinReplicas(JsonNode currentApp, int targetMinReplicas) {
        String bearerToken = acquireBearerToken();
        try {
            ObjectNode rootPatch = objectMapper.createObjectNode();
            ObjectNode propertiesNode = rootPatch.putObject("properties");

            JsonNode existingTemplate = currentApp.path("properties").path("template");
            ObjectNode templateNode = existingTemplate.isObject()
                    ? ((ObjectNode) existingTemplate.deepCopy())
                    : objectMapper.createObjectNode();

            JsonNode existingScale = templateNode.path("scale");
            ObjectNode scaleNode = existingScale.isObject()
                    ? ((ObjectNode) existingScale)
                    : templateNode.putObject("scale");

            scaleNode.put("minReplicas", targetMinReplicas);
            int currentMax = scaleNode.path("maxReplicas").asInt(1);
            if (currentMax < targetMinReplicas) {
                scaleNode.put("maxReplicas", targetMinReplicas);
            }

            propertiesNode.set("template", templateNode);

            armRestClient.patch()
                    .uri(containerAppArmUri)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(objectMapper.writeValueAsString(rootPatch))
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception ex) {
            throw new DomainException(
                    "Falha ao atualizar minReplicas=%d do Container App do WhatsApp no Azure ARM."
                            .formatted(targetMinReplicas),
                    ex
            );
        }
    }

    private GatewayStatus probeGatewayStatus() {
        try {
            String body = gatewayRestClient.get()
                    .uri("/health")
                    .header(EvolutionWhatsappAdapter.API_KEY_HEADER, whatsappApiKey)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(String.class);
            if (body == null || body.isBlank()) {
                return GatewayStatus.STARTING;
            }
            JsonNode health = objectMapper.readTree(body);
            String status = health.path("status").asText("");
            boolean connected = health.path("connected").asBoolean(false);
            boolean qrAvailable = health.path("qrAvailable").asBoolean(false);
            return resolveGatewayStatus(status, connected, qrAvailable);
        } catch (Exception ex) {
            log.debug("Gateway do WhatsApp ainda não respondeu ao healthcheck: {}", ex.getMessage());
            return GatewayStatus.STARTING;
        }
    }

    private static GatewayStatus resolveGatewayStatus(String rawStatus, boolean connected, boolean qrAvailable) {
        if (connected
                || "READY".equalsIgnoreCase(rawStatus)
                || "CONNECTED".equalsIgnoreCase(rawStatus)) {
            return GatewayStatus.READY;
        }
        if (qrAvailable
                || "QR_PENDING".equalsIgnoreCase(rawStatus)
                || "WAITING_QR".equalsIgnoreCase(rawStatus)) {
            return GatewayStatus.QR_PENDING;
        }
        return GatewayStatus.STARTING;
    }

    private static String nullableText(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        String text = node.asText();
        return text == null || text.isBlank() ? null : text;
    }

    private static Instant parseOptionalInstant(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(value.trim());
        } catch (Exception ignored) {
            return null;
        }
    }

    private String acquireBearerToken() {
        TokenRequestContext context = new TokenRequestContext().addScopes(managementScope);
        AccessToken token = tokenCredential.getTokenSync(context);
        if (token == null || token.getToken() == null || token.getToken().isBlank()) {
            throw new DomainException("Não foi possível obter token Managed Identity para o Azure ARM.");
        }
        return token.getToken();
    }

    private static int extractMinReplicas(JsonNode containerAppNode) {
        return containerAppNode
                .path("properties")
                .path("template")
                .path("scale")
                .path("minReplicas")
                .asInt(0);
    }

    private static URI buildContainerAppArmUri(CriticandoProperties.AzureArm arm) {
        String endpoint = trimTrailingSlash(requireNonBlank(arm.managementEndpoint(), "AZURE_ARM_ENDPOINT"));
        String subscriptionId = requireNonBlank(arm.subscriptionId(), "AZURE_SUBSCRIPTION_ID");
        String resourceGroup = requireNonBlank(arm.resourceGroupName(), "RESOURCE_GROUP_NAME");
        String containerAppName = requireNonBlank(arm.whatsappContainerAppName(), "WHATSAPP_CONTAINER_APP_NAME");
        String apiVersion = requireNonBlank(arm.apiVersion(), "AZURE_CONTAINER_APPS_API_VERSION");

        String rawUri = "%s/subscriptions/%s/resourceGroups/%s/providers/Microsoft.App/containerApps/%s?api-version=%s"
                .formatted(endpoint, subscriptionId, resourceGroup, containerAppName, apiVersion);
        return URI.create(rawUri);
    }

    private static String requireNonBlank(String value, String envName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("A variável de ambiente/configuração " + envName + " é obrigatória.");
        }
        return value.trim();
    }

    private static String trimTrailingSlash(String url) {
        String result = url.trim();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }
}
