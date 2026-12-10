package br.com.criticando.infrastructure.adapter.out.persistence;

import br.com.criticando.application.port.out.TrophyRepositoryPort;
import br.com.criticando.domain.exception.TrophyAlreadyAwardedException;
import br.com.criticando.domain.model.Trophy;
import br.com.criticando.infrastructure.adapter.out.persistence.document.TrophyDocument;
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

public class CosmosTrophyRepositoryAdapter implements TrophyRepositoryPort {

    private static final int HTTP_CONFLICT = 409;

    private final CosmosContainer container;
    private final CosmosPersistenceMapper mapper;

    public CosmosTrophyRepositoryAdapter(CosmosContainer container, CosmosPersistenceMapper mapper) {
        this.container = Objects.requireNonNull(container, "container é obrigatório.");
        this.mapper = Objects.requireNonNull(mapper, "mapper é obrigatório.");
    }

    @Override
    public boolean existsById(String trophyId) {
        SqlQuerySpec query = new SqlQuerySpec(
                "SELECT VALUE COUNT(1) FROM c WHERE c.id = @id",
                List.of(new SqlParameter("@id", trophyId))
        );
        return container.queryItems(query, new CosmosQueryRequestOptions(), Long.class)
                .stream()
                .findFirst()
                .map(count -> count != null && count > 0)
                .orElse(false);
    }

    @Override
    public Trophy save(Trophy trophy) {
        TrophyDocument document = mapper.toDocument(trophy);
        try {
            CosmosItemResponse<TrophyDocument> response = container.createItem(
                    document,
                    new PartitionKey(document.getCampaignId()),
                    new CosmosItemRequestOptions()
            );
            TrophyDocument saved = response.getItem() != null ? response.getItem() : document;
            return mapper.toDomain(saved);
        } catch (CosmosException ex) {
            if (ex.getStatusCode() == HTTP_CONFLICT) {
                throw new TrophyAlreadyAwardedException(
                        trophy.id(),
                        trophy.campaignId(),
                        trophy.playerDisplayName(),
                        trophy.achievementId()
                );
            }
            throw ex;
        }
    }

    private static final int HTTP_NOT_FOUND = 404;

    @Override
    public List<Trophy> findByCampaignId(String campaignId) {
        SqlQuerySpec query = new SqlQuerySpec(
                "SELECT * FROM c WHERE c.campaignId = @campaignId",
                List.of(new SqlParameter("@campaignId", campaignId))
        );
        CosmosQueryRequestOptions options = new CosmosQueryRequestOptions()
                .setPartitionKey(new PartitionKey(campaignId));
        return container.queryItems(query, options, TrophyDocument.class)
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public void deleteByCampaignId(String campaignId) {
        if (campaignId == null || campaignId.isBlank()) {
            return;
        }
        PartitionKey partitionKey = new PartitionKey(campaignId);
        for (Trophy trophy : findByCampaignId(campaignId)) {
            try {
                container.deleteItem(trophy.id(), partitionKey, new CosmosItemRequestOptions());
            } catch (CosmosException ex) {
                if (ex.getStatusCode() != HTTP_NOT_FOUND) {
                    throw ex;
                }
            }
        }
    }
}
