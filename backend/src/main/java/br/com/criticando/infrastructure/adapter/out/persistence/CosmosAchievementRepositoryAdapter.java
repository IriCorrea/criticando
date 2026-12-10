package br.com.criticando.infrastructure.adapter.out.persistence;

import br.com.criticando.application.port.out.AchievementRepositoryPort;
import br.com.criticando.domain.model.Achievement;
import br.com.criticando.infrastructure.adapter.out.persistence.document.AchievementDocument;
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

public class CosmosAchievementRepositoryAdapter implements AchievementRepositoryPort {

    private static final int HTTP_NOT_FOUND = 404;

    private final CosmosContainer container;
    private final CosmosPersistenceMapper mapper;

    public CosmosAchievementRepositoryAdapter(CosmosContainer container, CosmosPersistenceMapper mapper) {
        this.container = Objects.requireNonNull(container, "container é obrigatório.");
        this.mapper = Objects.requireNonNull(mapper, "mapper é obrigatório.");
    }

    @Override
    public Achievement save(Achievement achievement) {
        AchievementDocument document = mapper.toDocument(achievement);
        CosmosItemResponse<AchievementDocument> response = container.upsertItem(
                document,
                new PartitionKey(document.getScope()),
                new CosmosItemRequestOptions()
        );
        AchievementDocument saved = response.getItem() != null ? response.getItem() : document;
        return mapper.toDomain(saved);
    }

    @Override
    public Optional<Achievement> findById(String achievementId) {
        SqlQuerySpec query = new SqlQuerySpec(
                "SELECT * FROM c WHERE c.id = @id",
                List.of(new SqlParameter("@id", achievementId))
        );
        return container.queryItems(query, new CosmosQueryRequestOptions(), AchievementDocument.class)
                .stream()
                .findFirst()
                .map(mapper::toDomain);
    }

    @Override
    public List<Achievement> findByScope(String scope) {
        SqlQuerySpec query = new SqlQuerySpec(
                "SELECT * FROM c WHERE c.scope = @scope",
                List.of(new SqlParameter("@scope", scope))
        );
        CosmosQueryRequestOptions options = new CosmosQueryRequestOptions()
                .setPartitionKey(new PartitionKey(scope));
        return container.queryItems(query, options, AchievementDocument.class)
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public void delete(Achievement achievement) {
        if (achievement == null) {
            return;
        }
        try {
            container.deleteItem(
                    achievement.id(),
                    new PartitionKey(achievement.scope()),
                    new CosmosItemRequestOptions()
            );
        } catch (CosmosException ex) {
            if (ex.getStatusCode() != HTTP_NOT_FOUND) {
                throw ex;
            }
        }
    }
}
