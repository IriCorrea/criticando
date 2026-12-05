package br.com.criticando.domain.model;

import br.com.criticando.domain.exception.DomainException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CampaignSlugTest {

    @Test
    @DisplayName("Deve gerar slug URL-safe removendo acentos e caracteres especiais com sufixo único")
    void shouldGenerateUrlSafeSlugFromCampaignNameAndSuffix() {
        CampaignSlug slug = CampaignSlug.fromName("A Maldição de Strahd!", "9f3a");

        assertThat(slug.value()).isEqualTo("a-maldicao-de-strahd-9f3a");
        assertThat(slug).hasToString("a-maldicao-de-strahd-9f3a");
    }

    @Test
    @DisplayName("Deve gerar slugs distintos para campanhas de mesmo nome usando CampaignSlug.generate")
    void shouldGenerateUniqueSlugsForSameCampaignName() {
        CampaignSlug first = CampaignSlug.generate("Tormenta 20: Coração de Rubi");
        CampaignSlug second = CampaignSlug.generate("Tormenta 20: Coração de Rubi");

        assertThat(first.value()).startsWith("tormenta-20-coracao-de-rubi-");
        assertThat(second.value()).startsWith("tormenta-20-coracao-de-rubi-");
        assertThat(first).isNotEqualTo(second);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "Slug-Com-Maiuscula", "slug com espaco", "-hifen-inicial", "hifen-final-", "açaí-123"})
    @DisplayName("Deve rejeitar slugs malformados em CampaignSlug.of")
    void shouldRejectMalformedSlugs(String invalidSlug) {
        assertThatThrownBy(() -> CampaignSlug.of(invalidSlug))
                .isInstanceOf(DomainException.class);
    }
}
