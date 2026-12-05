package br.com.criticando.domain.model;

import br.com.criticando.domain.exception.DomainException;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;

public record PlayerName(String displayName, String normalizedKey) {

    private static final int MAX_LENGTH = 80;
    private static final Set<Character> FORBIDDEN_ID_CHARS = Set.of('/', '\\', '?', '#');

    public PlayerName {
        String cleanedDisplay = sanitizeDisplay(displayName);
        String expectedNormalized = normalize(cleanedDisplay);

        if (normalizedKey == null || !normalizedKey.equals(expectedNormalized)) {
            throw new DomainException(
                    "Chave normalizada inválida para PlayerName: esperado '%s', recebido '%s'."
                            .formatted(expectedNormalized, normalizedKey)
            );
        }
        displayName = cleanedDisplay;
    }

    public static PlayerName of(String rawName) {
        String cleanedDisplay = sanitizeDisplay(rawName);
        return new PlayerName(cleanedDisplay, normalize(cleanedDisplay));
    }

    public static String normalizeQueryFilter(String rawFilter) {
        return PlayerName.of(rawFilter).normalizedKey();
    }

    public boolean hasSameIdentityAs(PlayerName other) {
        return other != null && this.normalizedKey.equals(other.normalizedKey);
    }

    private static String sanitizeDisplay(String rawName) {
        if (rawName == null) {
            throw new DomainException("O nome do jogador é obrigatório.");
        }
        String collapsed = rawName.trim().replaceAll("\\s+", " ");
        if (collapsed.isBlank()) {
            throw new DomainException("O nome do jogador não pode estar em branco.");
        }
        if (collapsed.length() > MAX_LENGTH) {
            throw new DomainException(
                    "O nome do jogador deve ter no máximo %d caracteres.".formatted(MAX_LENGTH)
            );
        }
        for (int i = 0; i < collapsed.length(); i++) {
            char c = collapsed.charAt(i);
            if (FORBIDDEN_ID_CHARS.contains(c)) {
                throw new DomainException(
                        "O nome do jogador contém caractere inválido ('%s').".formatted(c)
                );
            }
        }
        return collapsed;
    }

    private static String normalize(String cleanedDisplay) {
        String withoutAccents = Normalizer.normalize(cleanedDisplay, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        String lowered = withoutAccents.toLowerCase(Locale.ROOT).trim();
        if (lowered.isBlank()) {
            throw new DomainException("O nome do jogador deve conter caracteres válidos após normalização.");
        }
        return lowered;
    }
}
