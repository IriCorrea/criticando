package br.com.criticando.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "criticando")
public record CriticandoProperties(
        Security security,
        Cosmos cosmos,
        Storage storage,
        Whatsapp whatsapp,
        AzureArm azureArm,
        Seeder seeder
) {

    public record Security(
            String googleClientId,
            String googleIssuerUri,
            String googleJwkSetUri,
            String webhookApiKey,
            List<String> corsAllowedOrigins
    ) {
    }

    public record Cosmos(
            boolean enabled,
            String endpoint,
            String key,
            String database,
            String campaignsContainer,
            String achievementsContainer,
            String trophiesContainer
    ) {
    }

    public record Storage(
            boolean enabled,
            String blobEndpoint,
            String connectionString,
            String containerName,
            String localBaseUrl
    ) {
    }

    public record Whatsapp(
            String gatewayUrl,
            String apiKey,
            String publicMuralBaseUrl,
            long autoSleepIdleHours,
            long autoSleepCheckIntervalMs,
            long wakeReadyTimeoutMs,
            long wakePollIntervalMs,
            boolean schedulerEnabled
    ) {
    }

    public record AzureArm(
            boolean enabled,
            String managementEndpoint,
            String subscriptionId,
            String resourceGroupName,
            String whatsappContainerAppName,
            String apiVersion,
            String managementScope
    ) {
    }

    public record Seeder(
            boolean enabled
    ) {
    }
}
