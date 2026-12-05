package br.com.criticando.domain.model;

import br.com.criticando.domain.exception.DomainException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlayerNameTest {

    @Test
    @DisplayName("Deve preservar displayName limpo e gerar normalizedKey sem acentos, trim e lowercase")
    void shouldPreserveDisplayNameAndGenerateNormalizedKey() {
        PlayerName player = PlayerName.of("  Árágõrn   Filho de Arathorn  ");

        assertThat(player.displayName()).isEqualTo("Árágõrn Filho de Arathorn");
        assertThat(player.normalizedKey()).isEqualTo("aragorn filho de arathorn");
    }

    @Test
    @DisplayName("Deve reconhecer mesma identidade de jogador independentemente de caixa alta ou acentuação")
    void shouldMatchSameIdentityAcrossAccentsAndCase() {
        PlayerName first = PlayerName.of("Éowyn");
        PlayerName second = PlayerName.of("  eowyn ");

        assertThat(first.hasSameIdentityAs(second)).isTrue();
        assertThat(first.normalizedKey()).isEqualTo(second.normalizedKey()).isEqualTo("eowyn");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "Aragorn/2", "Aragorn\\2", "Aragorn?1", "Aragorn#1"})
    @DisplayName("Deve rejeitar nomes em branco ou com caracteres proibidos no ID determinístico")
    void shouldRejectInvalidPlayerNames(String invalidInput) {
        assertThatThrownBy(() -> PlayerName.of(invalidInput))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("Deve rejeitar nome nulo ou maior que 80 caracteres")
    void shouldRejectNullOrTooLongPlayerName() {
        assertThatThrownBy(() -> PlayerName.of(null))
                .isInstanceOf(DomainException.class);

        String eightyOneChars = "A".repeat(81);
        assertThatThrownBy(() -> PlayerName.of(eightyOneChars))
                .isInstanceOf(DomainException.class);
    }
}
