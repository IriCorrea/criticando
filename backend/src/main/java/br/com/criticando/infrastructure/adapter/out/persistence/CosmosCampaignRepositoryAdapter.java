package br.com.criticando.infrastructure.adapter.out.persistence;

import br.com.criticando.application.port.out.CampaignRepositoryPort;
import br.com.criticando.domain.model.Campaign;
import br.com.criticando.infrastructure.adapter.out.persistence.document.CampaignDocument;
import br.com.criticando.infrastructure.adapter.out.persistence.mapper.CosmosPersistenceMapper;
import com.azure.cosmos.CosmosContainer;
import com.azure.cosmos.CosmosException;
import com.azure.cosmos.models.CosmosItemRequestOptions;
import com.azure.cosmos.models.CosmosItemResponse;
import com.azure.cosmos.models.CosmosQueryRequestOptions;
import com.azure.cosmos.models.PartitionKey;
import com.azure.cosmos.models.SqlParameter;
import com.azure.cosmos.models.SqlQuerySpec;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class CosmosCampaignRepositoryAdapter implements CampaignRepositoryPort {

    private static final int HTTP_NOT_FOUND = 404;

    private final CosmosContainer container;
    private final CosmosPersistenceMapper mapper;

    public CosmosCampaignRepositoryAdapter(CosmosContainer container, CosmosPersistenceMapper mapper) {
        this.container = Objects.requireNonNull(container, "container é obrigatório.");
        this.mapper = Objects.requireNonNull(mapper, "mapper é obrigatório.");
    }

    @Override
    public Campaign save(Campaign campaign) {
        CampaignDocument document = mapper.toDocument(campaign);
        CosmosItemResponse<CampaignDocument> response = container.upsertItem(
                document,
                new PartitionKey(document.getNarratorEmail()),
                new CosmosItemRequestOptions()
        );
        CampaignDocument saved = response.getItem() != null ? response.getItem() : document;
        return mapper.toDomain(saved);
    }

    @Override
    public Optional<Campaign> findById(String campaignId) {
        SqlQuerySpec query = new SqlQuerySpec(
                "SELECT * FROM c WHERE c.id = @id",
                List.of(new SqlParameter("@id", campaignId))
        );
        return container.queryItems(query, new CosmosQueryRequestOptions(), CampaignDocument.class)
                .stream()
                .findFirst()
                .map(mapper::toDomain);
    }

    @Override
    public List<Campaign> findByNarratorEmail(String narratorEmail) {
        SqlQuerySpec query = new SqlQuerySpec(
                "SELECT * FROM c WHERE c.narratorEmail = @narratorEmail",
                List.of(new SqlParameter("@narratorEmail", narratorEmail))
        );
        CosmosQueryRequestOptions options = new CosmosQueryRequestOptions()
                .setPartitionKey(new PartitionKey(narratorEmail));
        return container.queryItems(query, options, CampaignDocument.class)
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public Optional<Campaign> findByPublicSlug(String publicSlug) {
        SqlQuerySpec query = new SqlQuerySpec(
                "SELECT * FROM c WHERE c.publicSlug = @publicSlug",
                List.of(new SqlParameter("@publicSlug", publicSlug))
        );
        return container.queryItems(query, new CosmosQueryRequestOptions(), CampaignDocument.class)
                .stream()
                .findFirst()
                .map(mapper::toDomain);
    }

    @Override
    public Optional<Campaign> findByWhatsappTarget(String whatsappTarget) {
        SqlQuerySpec query = new SqlQuerySpec(
                "SELECT * FROM c WHERE c.whatsappTarget = @whatsappTarget",
                List.of(new SqlParameter("@whatsappTarget", whatsappTarget))
        );
        return container.queryItems(query, new CosmosQueryRequestOptions(), CampaignDocument.class)
                .stream()
                .findFirst()
                .map(mapper::toDomain);
    }

    @Override
    public void delete(Campaign campaign) {
        if (campaign == null) {
            return;
        }
        try {
            container.deleteItem(
                    campaign.id(),
                    new PartitionKey(campaign.narratorEmail()),
                    new CosmosItemRequestOptions()
            );
        } catch (CosmosException ex) {
            if (ex.getStatusCode() != HTTP_NOT_FOUND) {
                throw ex;
            }
        }
    }
}
