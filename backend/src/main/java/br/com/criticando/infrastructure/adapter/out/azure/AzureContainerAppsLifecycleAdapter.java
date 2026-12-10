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
    private static final String GATEWAY_TOKEN_HEADER = "x-gateway-token";
    private static final int MAX_LOG_BODY_LENGTH = 300;

    private final RestClient armRestClient;
    private final RestClient gatewayRestClient;
    private final TokenCredential tokenCredential;
    private final ObjectMapper objectMapper;
    private final URI containerAppArmUri;
    private final String managementScope;
    private final String configuredGatewayUrl;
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
        if (this.whatsappApiKey.isEmpty()) {
            log.warn("WHATSAPP_API_KEY está vazio no AzureContainerAppsLifecycleAdapter; chamadas ao /health e /qr do gateway podem falhar com HTTP 401.");
        }

        this.configuredGatewayUrl = normalizeGatewayUrl(
                requireNonBlank(
                        properties.whatsapp() != null ? properties.whatsapp().gatewayUrl() : null,
                        "WHATSAPP_GATEWAY_URL"
                )
        );

        this.armRestClient = armRestClientBuilder.build();
        this.gatewayRestClient = gatewayRestClientBuilder.baseUrl(this.configuredGatewayUrl).build();
    }

    @Override
    public GatewayStatus wakeGateway() {
        JsonNode currentApp = fetchContainerAppResource();
        int currentMinReplicas = extractMinReplicas(currentApp);
        if (currentMinReplicas < 1) {
            patchMinReplicas(currentApp, 1);
        }
        return probeGatewayHealth(currentApp).status();
    }

    @Override
    public GatewayStatus getGatewayStatus() {
        return getGatewayHealth().status();
    }

    @Override
    public GatewayHealthSnapshot getGatewayHealth() {
        JsonNode currentApp = fetchContainerAppResource();
        int minReplicas = extractMinReplicas(currentApp);
        if (minReplicas <= 0) {
            return new GatewayHealthSnapshot(GatewayStatus.SLEEPING, null);
        }
        return probeGatewayHealth(currentApp);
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

        QrProbeResult primary = executeQrProbe(configuredGatewayUrl, false);
        if (primary.succeeded()) {
            return primary.state();
        }

        String armFallbackBaseUrl = extractLiveIngressBaseUrl(currentApp);
        if (armFallbackBaseUrl != null && !armFallbackBaseUrl.equalsIgnoreCase(configuredGatewayUrl)) {
            log.warn(
                    "Tentando fallback de /qr no gateway usando o FQDN ativo do Azure ARM ({}/qr) porque WHATSAPP_GATEWAY_URL ({}) falhou.",
                    armFallbackBaseUrl,
                    configuredGatewayUrl
            );
            QrProbeResult fallback = executeQrProbe(armFallbackBaseUrl, true);
            if (fallback.succeeded()) {
                return fallback.state();
            }
        }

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

    private GatewayHealthSnapshot probeGatewayHealth(JsonNode currentApp) {
        HealthProbeResult primary = executeHealthProbe(configuredGatewayUrl, false);
        if (primary.succeeded()) {
            return primary.snapshot();
        }

        String armFallbackBaseUrl = extractLiveIngressBaseUrl(currentApp);
        if (armFallbackBaseUrl != null && !armFallbackBaseUrl.equalsIgnoreCase(configuredGatewayUrl)) {
            log.warn(
                    "Tentando fallback de /health no gateway usando o FQDN ativo do Azure ARM ({}/health) porque WHATSAPP_GATEWAY_URL ({}) falhou.",
                    armFallbackBaseUrl,
                    configuredGatewayUrl
            );
            HealthProbeResult fallback = executeHealthProbe(armFallbackBaseUrl, true);
            if (fallback.succeeded()) {
                return fallback.snapshot();
            }
        }

        return new GatewayHealthSnapshot(GatewayStatus.STARTING, null);
    }

    private HealthProbeResult executeHealthProbe(String baseUrl, boolean useAbsoluteUri) {
        String targetUrl = baseUrl + "/health";
        try {
            RestClient.RequestHeadersSpec<?> requestSpec = buildGatewayGetRequest(baseUrl, "/health", useAbsoluteUri);
            return requestSpec.exchange((request, response) -> {
                int statusCode = response.getStatusCode().value();
                String rawBody = new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8);

                if (statusCode == 401 || statusCode == 403) {
                    log.warn(
                            "Falha de autenticação (HTTP {}) ao consultar {}. Verifique se WHATSAPP_API_KEY coincide entre a API e o whatsapp-gateway.",
                            statusCode,
                            targetUrl
                    );
                    return HealthProbeResult.failure();
                }

                if (statusCode >= 300 && statusCode < 400) {
                    String location = response.getHeaders().getFirst(HttpHeaders.LOCATION);
                    log.warn(
                            "Redirecionamento inesperado (HTTP {}, Location={}) ao consultar {}. Verifique o esquema (http/https) de WHATSAPP_GATEWAY_URL.",
                            statusCode,
                            location,
                            targetUrl
                    );
                    return HealthProbeResult.failure();
                }

                if (statusCode < 200 || statusCode >= 300) {
                    log.warn(
                            "Gateway do WhatsApp respondeu HTTP {} ao consultar {} (body={}).",
                            statusCode,
                            targetUrl,
                            truncateForLog(rawBody)
                    );
                    return HealthProbeResult.failure();
                }

                if (rawBody.isBlank()) {
                    log.warn("Gateway do WhatsApp retornou corpo vazio (HTTP {}) ao consultar {}.", statusCode, targetUrl);
                    return HealthProbeResult.failure();
                }

                try {
                    GatewayHealthSnapshot snapshot = parseHealthPayload(rawBody);
                    return HealthProbeResult.success(snapshot);
                } catch (Exception parseEx) {
                    log.warn(
                            "Falha ao interpretar JSON de {} (HTTP {}, body={}): {}",
                            targetUrl,
                            statusCode,
                            truncateForLog(rawBody),
                            describeException(parseEx)
                    );
                    return HealthProbeResult.failure();
                }
            });
        } catch (Exception ex) {
            log.warn(
                    "Falha de comunicação ao consultar {} no gateway do WhatsApp: {}",
                    targetUrl,
                    describeException(ex)
            );
            return HealthProbeResult.failure();
        }
    }

    private QrProbeResult executeQrProbe(String baseUrl, boolean useAbsoluteUri) {
        String targetUrl = baseUrl + "/qr";
        try {
            RestClient.RequestHeadersSpec<?> requestSpec = buildGatewayGetRequest(baseUrl, "/qr", useAbsoluteUri);
            return requestSpec.exchange((request, response) -> {
                int statusCode = response.getStatusCode().value();
                String rawBody = new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8);

                if (statusCode == 401 || statusCode == 403) {
                    log.warn(
                            "Falha de autenticação (HTTP {}) ao consultar {}. Verifique se WHATSAPP_API_KEY coincide entre a API e o whatsapp-gateway.",
                            statusCode,
                            targetUrl
                    );
                    return QrProbeResult.failure();
                }

                if (statusCode >= 300 && statusCode < 400) {
                    String location = response.getHeaders().getFirst(HttpHeaders.LOCATION);
                    log.warn(
                            "Redirecionamento inesperado (HTTP {}, Location={}) ao consultar {}.",
                            statusCode,
                            location,
                            targetUrl
                    );
                    return QrProbeResult.failure();
                }

                if (statusCode == 204 || (statusCode == 202 && rawBody.isBlank())) {
                    return QrProbeResult.success(new GatewayQrState(
                            GatewayStatus.STARTING,
                            false,
                            false,
                            null,
                            null,
                            null,
                            "QR Code ainda não disponível. Aguarde a inicialização do gateway."
                    ));
                }

                if (statusCode != 200 && statusCode != 202 && statusCode != 409) {
                    log.warn(
                            "Gateway do WhatsApp respondeu HTTP {} ao consultar {} (body={}).",
                            statusCode,
                            targetUrl,
                            truncateForLog(rawBody)
                    );
                    return QrProbeResult.failure();
                }

                if (rawBody.isBlank()) {
                    log.warn("Gateway do WhatsApp retornou corpo vazio (HTTP {}) ao consultar {}.", statusCode, targetUrl);
                    return QrProbeResult.failure();
                }

                try {
                    JsonNode payload = objectMapper.readTree(rawBody);
                    boolean connected = payload.path("connected").asBoolean(statusCode == 409);
                    String qr = nullableText(payload.path("qr"));
                    String qrDataUrl = nullableText(payload.path("qrDataUrl"));
                    Instant updatedAt = parseOptionalInstant(
                            firstNonBlank(nullableText(payload.path("updatedAt")), nullableText(payload.path("qrUpdatedAt")))
                    );
                    boolean qrAvailable = payload.path("qrAvailable").asBoolean(qr != null || qrDataUrl != null);
                    String rawStatus = firstNonBlank(nullableText(payload.path("status")), nullableText(payload.path("state")));
                    GatewayStatus mappedStatus = resolveGatewayStatus(rawStatus, connected, qrAvailable);
                    String message = nullableText(payload.path("message"));

                    return QrProbeResult.success(new GatewayQrState(
                            mappedStatus,
                            connected,
                            qrAvailable && !connected,
                            connected ? null : qr,
                            connected ? null : qrDataUrl,
                            connected ? null : updatedAt,
                            message
                    ));
                } catch (Exception parseEx) {
                    log.warn(
                            "Falha ao interpretar JSON de {} (HTTP {}, body={}): {}",
                            targetUrl,
                            statusCode,
                            truncateForLog(rawBody),
                            describeException(parseEx)
                    );
                    return QrProbeResult.failure();
                }
            });
        } catch (Exception ex) {
            log.warn(
                    "Falha de comunicação ao consultar {} no gateway do WhatsApp: {}",
                    targetUrl,
                    describeException(ex)
            );
            return QrProbeResult.failure();
        }
    }

    private RestClient.RequestHeadersSpec<?> buildGatewayGetRequest(String baseUrl, String path, boolean useAbsoluteUri) {
        RestClient.RequestHeadersUriSpec<?> getSpec = gatewayRestClient.get();
        RestClient.RequestHeadersSpec<?> spec = useAbsoluteUri
                ? getSpec.uri(URI.create(baseUrl + path))
                : getSpec.uri(path);
        spec = spec.accept(MediaType.APPLICATION_JSON);
        if (!whatsappApiKey.isEmpty()) {
            spec = spec
                    .header(EvolutionWhatsappAdapter.API_KEY_HEADER, whatsappApiKey)
                    .header(GATEWAY_TOKEN_HEADER, whatsappApiKey);
        }
        return spec;
    }

    private GatewayHealthSnapshot parseHealthPayload(String rawBody) throws Exception {
        JsonNode health = objectMapper.readTree(rawBody);
        String rawStatus = firstNonBlank(nullableText(health.path("status")), nullableText(health.path("state")));
        boolean connected = health.path("connected").asBoolean(false);
        Instant qrUpdatedAt = parseOptionalInstant(
                firstNonBlank(nullableText(health.path("qrUpdatedAt")), nullableText(health.path("updatedAt")))
        );
        boolean qrAvailable = health.path("qrAvailable").asBoolean(false)
                || nullableText(health.path("qr")) != null
                || qrUpdatedAt != null;
        GatewayStatus mappedStatus = resolveGatewayStatus(rawStatus, connected, qrAvailable);
        return new GatewayHealthSnapshot(mappedStatus, connected ? null : qrUpdatedAt);
    }

    private static GatewayStatus resolveGatewayStatus(String rawStatus, boolean connected, boolean qrAvailable) {
        String normalizedStatus = rawStatus == null ? "" : rawStatus.trim();
        if (connected
                || "READY".equalsIgnoreCase(normalizedStatus)
                || "CONNECTED".equalsIgnoreCase(normalizedStatus)
                || "OPEN".equalsIgnoreCase(normalizedStatus)) {
            return GatewayStatus.READY;
        }
        if (qrAvailable
                || "QR_PENDING".equalsIgnoreCase(normalizedStatus)
                || "WAITING_QR".equalsIgnoreCase(normalizedStatus)
                || "PAIRING".equalsIgnoreCase(normalizedStatus)) {
            return GatewayStatus.QR_PENDING;
        }
        return GatewayStatus.STARTING;
    }

    private static String extractLiveIngressBaseUrl(JsonNode containerAppNode) {
        String fqdn = nullableText(
                containerAppNode
                        .path("properties")
                        .path("configuration")
                        .path("ingress")
                        .path("fqdn")
        );
        if (fqdn == null) {
            return null;
        }
        return normalizeGatewayUrl(fqdn);
    }

    private static String normalizeGatewayUrl(String rawUrl) {
        String trimmed = rawUrl.trim();
        while (trimmed.matches("(?i)^https?://https?://.*")) {
            trimmed = trimmed.replaceFirst("(?i)^https?://", "");
        }
        if (!trimmed.matches("(?i)^https?://.*")) {
            trimmed = "https://" + trimmed;
        }
        return trimTrailingSlash(trimmed);
    }

    private static String firstNonBlank(String primary, String fallback) {
        if (primary != null && !primary.isBlank()) {
            return primary;
        }
        return fallback;
    }

    private static String nullableText(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        String text = node.asText();
        return text == null || text.isBlank() ? null : text.trim();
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

    private static String describeException(Throwable ex) {
        Throwable root = ex;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        if (root == ex) {
            return ex.getClass().getSimpleName() + ": " + ex.getMessage();
        }
        return ex.getClass().getSimpleName() + ": " + ex.getMessage()
                + " (causa raiz: " + root.getClass().getSimpleName() + ": " + root.getMessage() + ")";
    }

    private static String truncateForLog(String rawBody) {
        if (rawBody == null || rawBody.isBlank()) {
            return "<vazio>";
        }
        String compact = rawBody.replaceAll("\\s+", " ").trim();
        if (compact.length() <= MAX_LOG_BODY_LENGTH) {
            return compact;
        }
        return compact.substring(0, MAX_LOG_BODY_LENGTH) + "...";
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

    private record HealthProbeResult(boolean succeeded, GatewayHealthSnapshot snapshot) {
        static HealthProbeResult success(GatewayHealthSnapshot snapshot) {
            return new HealthProbeResult(true, snapshot);
        }

        static HealthProbeResult failure() {
            return new HealthProbeResult(false, null);
        }
    }

    private record QrProbeResult(boolean succeeded, GatewayQrState state) {
        static QrProbeResult success(GatewayQrState state) {
            return new QrProbeResult(true, state);
        }

        static QrProbeResult failure() {
            return new QrProbeResult(false, null);
        }
    }
}
