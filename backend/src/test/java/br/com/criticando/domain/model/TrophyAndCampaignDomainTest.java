package br.com.criticando.domain.model;

import br.com.criticando.domain.exception.DomainException;
import br.com.criticando.domain.exception.UnauthorizedCampaignAccessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TrophyAndCampaignDomainTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-02T23:15:00Z");

    @Test
    @DisplayName("Trophy.award deve gerar ID determinístico ${campaignId}_${playerNormalizedKey}_${achievementId}")
    void shouldCreateTrophyWithDeterministicId() {
        Campaign campaign = Campaign.restore(
                "camp123",
                "narrador@gmail.com",
                "A Maldição de Strahd",
                CampaignSlug.of("a-maldicao-de-strahd-9f3a"),
                "120363044918273645@g.us",
                FIXED_INSTANT
        );
        Achievement globalAchievement = Achievement.restore(
                "ach456",
                Achievement.GLOBAL_SCOPE,
                "Acerto Crítico!",
                "Tirou 20 natural no momento decisivo da cena.",
                "https://storage.example/achievements/orig-123.png",
                "https://storage.example/achievements/sticker-123.webp",
                Achievement.SYSTEM_CREATOR
        );

        Trophy trophy = Trophy.award(
                campaign,
                globalAchievement,
                PlayerName.of("  Árágõrn "),
                "NARRADOR@gmail.com",
                FIXED_INSTANT
        );

        assertThat(trophy.id()).isEqualTo("camp123_aragorn_ach456");
        assertThat(trophy.playerDisplayName()).isEqualTo("Árágõrn");
        assertThat(trophy.playerNormalizedKey()).isEqualTo("aragorn");
        assertThat(trophy.awardedBy()).isEqualTo("narrador@gmail.com");
        assertThat(trophy.achievementTitle()).isEqualTo("Acerto Crítico!");
    }

    @Test
    @DisplayName("Trophy.award deve impedir concessão por narrador que não é dono da campanha")
    void shouldRejectAwardByUnauthorizedNarrator() {
        Campaign campaign = Campaign.create("mestre1@gmail.com", "Mesa 1", "1203630001@g.us", FIXED_INSTANT);
        Achievement achievement = Achievement.createGlobal(
                " Falha Crítica ",
                "Tirou 1 natural.",
                "https://storage.example/orig.png",
                "https://storage.example/sticker.webp"
        );

        assertThatThrownBy(() -> Trophy.award(
                campaign,
                achievement,
                PlayerName.of("Legolas"),
                "intruso@gmail.com",
                FIXED_INSTANT
        )).isInstanceOf(UnauthorizedCampaignAccessException.class);
    }

    @Test
    @DisplayName("Trophy.award deve rejeitar conquista customizada pertencente a outra campanha")
    void shouldRejectCustomAchievementFromDifferentCampaign() {
        Campaign campaignA = Campaign.restore(
                "camp-a",
                "mestre@gmail.com",
                "Campanha A",
                CampaignSlug.of("campanha-a-1111"),
                "1203630001@g.us",
                FIXED_INSTANT
        );
        Achievement achievementFromCampaignB = Achievement.createForCampaign(
                "ach-b",
                "camp-b",
                "Segredo de B",
                "Exclusiva da campanha B",
                "https://storage.example/orig.png",
                "https://storage.example/sticker.webp",
                "mestre@gmail.com"
        );

        assertThatThrownBy(() -> Trophy.award(
                campaignA,
                achievementFromCampaignB,
                PlayerName.of("Gimli"),
                "mestre@gmail.com",
                FIXED_INSTANT
        )).isInstanceOf(DomainException.class)
                .hasMessageContaining("camp-a");
    }

    @Test
    @DisplayName("Campaign.create deve rejeitar link de convite cru ou código sem resolução, preservando JID @g.us e restore legado")
    void shouldRejectRawInviteLinksInCampaignCreate() {
        assertThatThrownBy(() -> Campaign.create(
                "mestre@gmail.com",
                "Mesa Inválida",
                "https://chat.whatsapp.com/H7hsAZfXNJA00A0WUDADmr?s=sh&p=a&iam=2",
                FIXED_INSTANT
        )).isInstanceOf(DomainException.class)
                .hasMessageContaining("@g.us");

        assertThatThrownBy(() -> Campaign.create(
                "mestre@gmail.com",
                "Mesa Inválida",
                "H7hsAZfXNJA00A0WUDADmr",
                FIXED_INSTANT
        )).isInstanceOf(DomainException.class)
                .hasMessageContaining("@g.us");

        Campaign valid = Campaign.create("mestre@gmail.com", "Mesa Válida", "120363044918273645@g.us", FIXED_INSTANT);
        assertThat(valid.whatsappTarget()).isEqualTo("120363044918273645@g.us");

        // Restore permanece tolerante para não quebrar leitura de registros legados já gravados
        Campaign legacyRestored = Campaign.restore(
                "legacy-1",
                "mestre@gmail.com",
                "Mesa Legada",
                CampaignSlug.of("mesa-legada-1234"),
                "https://chat.whatsapp.com/H7hsAZfXNJA00A0WUDADmr?s=sh&p=a&iam=2",
                FIXED_INSTANT
        );
        assertThat(legacyRestored.id()).isEqualTo("legacy-1");
    }
}
