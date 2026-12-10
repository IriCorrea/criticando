package br.com.criticando.infrastructure.adapter.out.persistence;

import br.com.criticando.domain.exception.TrophyAlreadyAwardedException;
import br.com.criticando.domain.model.Achievement;
import br.com.criticando.domain.model.Campaign;
import br.com.criticando.domain.model.PlayerName;
import br.com.criticando.domain.model.Trophy;
import br.com.criticando.infrastructure.adapter.out.persistence.document.AchievementDocument;
import br.com.criticando.infrastructure.adapter.out.persistence.document.CampaignDocument;
import br.com.criticando.infrastructure.adapter.out.persistence.document.TrophyDocument;
import br.com.criticando.infrastructure.adapter.out.persistence.mapper.CosmosPersistenceMapper;
import com.azure.cosmos.CosmosContainer;
import com.azure.cosmos.CosmosException;
import com.azure.cosmos.models.CosmosItemRequestOptions;
import com.azure.cosmos.models.CosmosItemResponse;
import com.azure.cosmos.models.CosmosQueryRequestOptions;
import com.azure.cosmos.models.PartitionKey;
import com.azure.cosmos.models.SqlQuerySpec;
import com.azure.cosmos.util.CosmosPagedIterable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CosmosPersistenceAdaptersTest {

    private final CosmosPersistenceMapper mapper = new CosmosPersistenceMapper();

    @Test
    @DisplayName("CosmosCampaignRepositoryAdapter deve persistir e consultar campanhas usando partition key /narratorEmail")
    @SuppressWarnings("unchecked")
    void campaignAdapterShouldSaveAndQueryByNarratorEmail() {
        CosmosContainer container = mock(CosmosContainer.class);
        CosmosItemResponse<CampaignDocument> itemResponse = mock(CosmosItemResponse.class);
        CosmosPagedIterable<CampaignDocument> pagedIterable = mock(CosmosPagedIterable.class);

        Campaign campaign = Campaign.create(
                "mestre@rpg.com",
                "A Maldição de Strahd",
                "120363000000000@g.us",
                Instant.parse("2026-12-04T20:00:00Z")
        );
        CampaignDocument doc = mapper.toDocument(campaign);

        when(itemResponse.getItem()).thenReturn(doc);
        when(container.upsertItem(any(CampaignDocument.class), eq(new PartitionKey("mestre@rpg.com")), any(CosmosItemRequestOptions.class)))
                .thenReturn(itemResponse);
        when(pagedIterable.stream()).thenReturn(Stream.of(doc));
        when(container.queryItems(any(SqlQuerySpec.class), any(CosmosQueryRequestOptions.class), eq(CampaignDocument.class)))
                .thenReturn(pagedIterable);

        CosmosCampaignRepositoryAdapter adapter = new CosmosCampaignRepositoryAdapter(container, mapper);

        Campaign saved = adapter.save(campaign);
        assertThat(saved).isEqualTo(campaign);

        List<Campaign> found = adapter.findByNarratorEmail("mestre@rpg.com");
        assertThat(found).containsExactly(campaign);
        verify(container).upsertItem(any(CampaignDocument.class), eq(new PartitionKey("mestre@rpg.com")), any(CosmosItemRequestOptions.class));
    }

    @Test
    @DisplayName("CosmosAchievementRepositoryAdapter deve persistir e listar conquistas usando partition key /scope")
    @SuppressWarnings("unchecked")
    void achievementAdapterShouldSaveAndFindByScope() {
        CosmosContainer container = mock(CosmosContainer.class);
        CosmosItemResponse<AchievementDocument> itemResponse = mock(CosmosItemResponse.class);
        CosmosPagedIterable<AchievementDocument> pagedIterable = mock(CosmosPagedIterable.class);

        Achievement achievement = Achievement.createGlobal(
                "Acerto Crítico!",
                "Tirou 20 natural.",
                "https://media.example.test/orig.png",
                "https://media.example.test/sticker.webp"
        );
        AchievementDocument doc = mapper.toDocument(achievement);

        when(itemResponse.getItem()).thenReturn(doc);
        when(container.upsertItem(any(AchievementDocument.class), eq(new PartitionKey("GLOBAL")), any(CosmosItemRequestOptions.class)))
                .thenReturn(itemResponse);
        when(pagedIterable.stream()).thenReturn(Stream.of(doc));
        when(container.queryItems(any(SqlQuerySpec.class), any(CosmosQueryRequestOptions.class), eq(AchievementDocument.class)))
                .thenReturn(pagedIterable);

        CosmosAchievementRepositoryAdapter adapter = new CosmosAchievementRepositoryAdapter(container, mapper);

        assertThat(adapter.save(achievement)).isEqualTo(achievement);
        assertThat(adapter.findByScope("GLOBAL")).containsExactly(achievement);
    }

    @Test
    @DisplayName("CosmosTrophyRepositoryAdapter deve traduzir conflito HTTP 409 do Cosmos DB em TrophyAlreadyAwardedException")
    void trophyAdapterShouldTranslateCosmos409ConflictToTrophyAlreadyAwardedException() {
        CosmosContainer container = mock(CosmosContainer.class);
        CosmosException conflict = mock(CosmosException.class);
        when(conflict.getStatusCode()).thenReturn(409);

        Campaign campaign = Campaign.create(
                "mestre@rpg.com",
                "Tormenta",
                "120363111@g.us",
                Instant.parse("2026-12-04T20:00:00Z")
        );
        Achievement achievement = Achievement.createGlobal(
                "Acerto Crítico!",
                "Tirou 20 natural.",
                "https://media.example.test/orig.png",
                "https://media.example.test/sticker.webp"
        );
        Trophy trophy = Trophy.award(
                campaign,
                achievement,
                PlayerName.of("Aragorn"),
                "mestre@rpg.com",
                Instant.parse("2026-12-04T20:05:00Z")
        );

        when(container.createItem(any(TrophyDocument.class), eq(new PartitionKey(campaign.id())), any(CosmosItemRequestOptions.class)))
                .thenThrow(conflict);

        CosmosTrophyRepositoryAdapter adapter = new CosmosTrophyRepositoryAdapter(container, mapper);

        assertThatThrownBy(() -> adapter.save(trophy))
                .isInstanceOf(TrophyAlreadyAwardedException.class)
                .hasMessageContaining("Aragorn");
    }

    @Test
    @DisplayName("Adaptadores Cosmos devem excluir campanhas, conquistas e troféus usando suas respectivas partition keys")
    @SuppressWarnings("unchecked")
    void cosmosAdaptersShouldDeleteUsingPartitionKeys() {
        CosmosContainer campaignContainer = mock(CosmosContainer.class);
        CosmosContainer achievementContainer = mock(CosmosContainer.class);
        CosmosContainer trophyContainer = mock(CosmosContainer.class);

        Campaign campaign = Campaign.create(
                "mestre@rpg.com",
                "Tormenta",
                "120363111@g.us",
                Instant.parse("2026-12-04T20:00:00Z")
        );
        Achievement achievement = Achievement.createForCampaign(
                "ach-1",
                campaign.id(),
                "Custom",
                "Desc",
                "https://media.example.test/orig.png",
                "https://media.example.test/sticker.webp",
                "mestre@rpg.com"
        );
        Trophy trophy = Trophy.award(
                campaign,
                achievement,
                PlayerName.of("Aragorn"),
                "mestre@rpg.com",
                Instant.parse("2026-12-04T20:05:00Z")
        );
        CosmosPagedIterable<TrophyDocument> trophyPages = mock(CosmosPagedIterable.class);
        when(trophyPages.stream()).thenReturn(Stream.of(mapper.toDocument(trophy)));
        when(trophyContainer.queryItems(any(SqlQuerySpec.class), any(CosmosQueryRequestOptions.class), eq(TrophyDocument.class)))
                .thenReturn(trophyPages);

        new CosmosCampaignRepositoryAdapter(campaignContainer, mapper).delete(campaign);
        new CosmosAchievementRepositoryAdapter(achievementContainer, mapper).delete(achievement);
        new CosmosTrophyRepositoryAdapter(trophyContainer, mapper).deleteByCampaignId(campaign.id());

        verify(campaignContainer).deleteItem(eq(campaign.id()), eq(new PartitionKey("mestre@rpg.com")), any(CosmosItemRequestOptions.class));
        verify(achievementContainer).deleteItem(eq("ach-1"), eq(new PartitionKey("campaign:" + campaign.id())), any(CosmosItemRequestOptions.class));
        verify(trophyContainer).deleteItem(eq(trophy.id()), eq(new PartitionKey(campaign.id())), any(CosmosItemRequestOptions.class));
    }
}
