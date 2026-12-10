package br.com.criticando.infrastructure.config;

import br.com.criticando.application.port.out.AchievementRepositoryPort;
import br.com.criticando.application.port.out.CampaignRepositoryPort;
import br.com.criticando.application.port.out.GatewayLifecyclePort;
import br.com.criticando.application.port.out.MediaStoragePort;
import br.com.criticando.application.port.out.TrophyRepositoryPort;
import br.com.criticando.infrastructure.adapter.out.azure.AzureContainerAppsLifecycleAdapter;
import br.com.criticando.infrastructure.adapter.out.azure.LocalGatewayLifecycleAdapter;
import br.com.criticando.infrastructure.adapter.out.persistence.CosmosAchievementRepositoryAdapter;
import br.com.criticando.infrastructure.adapter.out.persistence.CosmosCampaignRepositoryAdapter;
import br.com.criticando.infrastructure.adapter.out.persistence.CosmosTrophyRepositoryAdapter;
import br.com.criticando.infrastructure.adapter.out.persistence.InMemoryAchievementRepositoryAdapter;
import br.com.criticando.infrastructure.adapter.out.persistence.InMemoryCampaignRepositoryAdapter;
import br.com.criticando.infrastructure.adapter.out.persistence.InMemoryTrophyRepositoryAdapter;
import br.com.criticando.infrastructure.adapter.out.persistence.mapper.CosmosPersistenceMapper;
import br.com.criticando.infrastructure.adapter.out.storage.AzureBlobStorageAdapter;
import br.com.criticando.infrastructure.adapter.out.storage.InMemoryMediaStorageAdapter;
import com.azure.core.credential.AzureKeyCredential;
import com.azure.core.credential.TokenCredential;
import com.azure.cosmos.ConsistencyLevel;
import com.azure.cosmos.CosmosClient;
import com.azure.cosmos.CosmosClientBuilder;
import com.azure.cosmos.CosmosDatabase;
import com.azure.identity.DefaultAzureCredentialBuilder;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.BlobServiceClient;
import com.azure.storage.blob.BlobServiceClientBuilder;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration
public class AzureClientsConfig {

    @Bean
    @ConditionalOnMissingBean(TokenCredential.class)
    public TokenCredential azureTokenCredential() {
        return new DefaultAzureCredentialBuilder().build();
    }

    @Configuration
    @ConditionalOnProperty(prefix = "criticando.cosmos", name = "enabled", havingValue = "true", matchIfMissing = true)
    static class CosmosPersistenceConfig {

        @Bean(destroyMethod = "close")
        @ConditionalOnMissingBean(CosmosClient.class)
        public CosmosClient cosmosClient(CriticandoProperties properties, TokenCredential tokenCredential) {
            String endpoint = requireNonBlank(properties.cosmos().endpoint(), "COSMOS_ENDPOINT");
            CosmosClientBuilder builder = new CosmosClientBuilder()
                    .endpoint(endpoint)
                    .consistencyLevel(ConsistencyLevel.SESSION);

            String key = properties.cosmos().key();
            if (key != null && !key.isBlank()) {
                builder.credential(new AzureKeyCredential(key.trim()));
            } else {
                builder.credential(tokenCredential);
            }
            return builder.buildClient();
        }

        @Bean
        @ConditionalOnMissingBean(CosmosDatabase.class)
        public CosmosDatabase cosmosDatabase(CosmosClient cosmosClient, CriticandoProperties properties) {
            String databaseName = requireNonBlank(properties.cosmos().database(), "COSMOS_DATABASE");
            return cosmosClient.getDatabase(databaseName);
        }

        @Bean
        @ConditionalOnMissingBean(CampaignRepositoryPort.class)
        public CampaignRepositoryPort cosmosCampaignRepositoryAdapter(
                CosmosDatabase database,
                CosmosPersistenceMapper mapper,
                CriticandoProperties properties
        ) {
            String containerName = requireNonBlank(
                    properties.cosmos().campaignsContainer(),
                    "COSMOS_CAMPAIGNS_CONTAINER"
            );
            return new CosmosCampaignRepositoryAdapter(database.getContainer(containerName), mapper);
        }

        @Bean
        @ConditionalOnMissingBean(AchievementRepositoryPort.class)
        public AchievementRepositoryPort cosmosAchievementRepositoryAdapter(
                CosmosDatabase database,
                CosmosPersistenceMapper mapper,
                CriticandoProperties properties
        ) {
            String containerName = requireNonBlank(
                    properties.cosmos().achievementsContainer(),
                    "COSMOS_ACHIEVEMENTS_CONTAINER"
            );
            return new CosmosAchievementRepositoryAdapter(database.getContainer(containerName), mapper);
        }

        @Bean
        @ConditionalOnMissingBean(TrophyRepositoryPort.class)
        public TrophyRepositoryPort cosmosTrophyRepositoryAdapter(
                CosmosDatabase database,
                CosmosPersistenceMapper mapper,
                CriticandoProperties properties
        ) {
            String containerName = requireNonBlank(
                    properties.cosmos().trophiesContainer(),
                    "COSMOS_TROPHIES_CONTAINER"
            );
            return new CosmosTrophyRepositoryAdapter(database.getContainer(containerName), mapper);
        }
    }

    @Configuration
    @ConditionalOnProperty(prefix = "criticando.cosmos", name = "enabled", havingValue = "false")
    static class LocalInMemoryPersistenceConfig {

        @Bean
        @ConditionalOnMissingBean(CampaignRepositoryPort.class)
        public CampaignRepositoryPort inMemoryCampaignRepositoryAdapter() {
            return new InMemoryCampaignRepositoryAdapter();
        }

        @Bean
        @ConditionalOnMissingBean(AchievementRepositoryPort.class)
        public AchievementRepositoryPort inMemoryAchievementRepositoryAdapter() {
            return new InMemoryAchievementRepositoryAdapter();
        }

        @Bean
        @ConditionalOnMissingBean(TrophyRepositoryPort.class)
        public TrophyRepositoryPort inMemoryTrophyRepositoryAdapter() {
            return new InMemoryTrophyRepositoryAdapter();
        }
    }

    @Configuration
    @ConditionalOnProperty(prefix = "criticando.storage", name = "enabled", havingValue = "true", matchIfMissing = true)
    static class AzureBlobConfig {

        @Bean
        @ConditionalOnMissingBean(BlobContainerClient.class)
        public BlobContainerClient blobContainerClient(
                CriticandoProperties properties,
                TokenCredential tokenCredential
        ) {
            String containerName = requireNonBlank(properties.storage().containerName(), "BLOB_CONTAINER_NAME");
            String connectionString = properties.storage().connectionString();

            BlobServiceClientBuilder serviceBuilder = new BlobServiceClientBuilder();
            if (connectionString != null && !connectionString.isBlank()) {
                serviceBuilder.connectionString(connectionString.trim());
            } else {
                String blobEndpoint = requireNonBlank(properties.storage().blobEndpoint(), "STORAGE_BLOB_ENDPOINT");
                serviceBuilder.endpoint(blobEndpoint).credential(tokenCredential);
            }

            BlobServiceClient serviceClient = serviceBuilder.buildClient();
            return serviceClient.getBlobContainerClient(containerName);
        }

        @Bean
        @ConditionalOnMissingBean(MediaStoragePort.class)
        public MediaStoragePort azureBlobStorageAdapter(BlobContainerClient blobContainerClient) {
            return new AzureBlobStorageAdapter(blobContainerClient);
        }
    }

    @Configuration
    @ConditionalOnProperty(prefix = "criticando.storage", name = "enabled", havingValue = "false")
    static class LocalInMemoryStorageConfig {

        @Bean
        @ConditionalOnMissingBean(MediaStoragePort.class)
        public MediaStoragePort inMemoryMediaStorageAdapter(CriticandoProperties properties) {
            String baseUrl = properties.storage() != null ? properties.storage().localBaseUrl() : null;
            return new InMemoryMediaStorageAdapter(baseUrl);
        }
    }

    @Configuration
    @ConditionalOnProperty(prefix = "criticando.azure-arm", name = "enabled", havingValue = "true", matchIfMissing = true)
    static class AzureArmLifecycleConfig {

        @Bean
        @ConditionalOnMissingBean(GatewayLifecyclePort.class)
        public GatewayLifecyclePort azureContainerAppsLifecycleAdapter(
                TokenCredential tokenCredential,
                ObjectMapper objectMapper,
                CriticandoProperties properties
        ) {
            HttpClient httpClient = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(10))
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build();
            JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
            requestFactory.setReadTimeout(Duration.ofSeconds(15));

            RestClient.Builder armBuilder = RestClient.builder().requestFactory(requestFactory);
            RestClient.Builder gatewayBuilder = RestClient.builder().requestFactory(requestFactory);

            return new AzureContainerAppsLifecycleAdapter(
                    armBuilder,
                    gatewayBuilder,
                    tokenCredential,
                    objectMapper,
                    properties
            );
        }
    }

    @Configuration
    @ConditionalOnProperty(prefix = "criticando.azure-arm", name = "enabled", havingValue = "false")
    static class LocalLifecycleConfig {

        @Bean
        @ConditionalOnMissingBean(GatewayLifecyclePort.class)
        public GatewayLifecyclePort localGatewayLifecycleAdapter() {
            return new LocalGatewayLifecycleAdapter();
        }
    }

    private static String requireNonBlank(String value, String envVarName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(
                    "A configuração obrigatória '" + envVarName + "' não foi informada via variável de ambiente."
            );
        }
        return value.trim();
    }
}
