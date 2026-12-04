package br.com.criticando.domain.model;

import br.com.criticando.domain.exception.DomainException;

import java.text.Normalizer;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

public record CampaignSlug(String value) {

    private static final int MAX_SLUG_LENGTH = 160;
    private static final int MAX_BASE_LENGTH = 120;
    private static final Pattern VALID_SLUG_PATTERN = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");

    public CampaignSlug {
        if (value == null || value.isBlank()) {
            throw new DomainException("O slug público da campanha é obrigatório.");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_SLUG_LENGTH) {
            throw new DomainException(
                    "O slug público da campanha deve ter no máximo %d caracteres.".formatted(MAX_SLUG_LENGTH)
            );
        }
        if (!VALID_SLUG_PATTERN.matcher(trimmed).matches()) {
            throw new DomainException(
                    "Formato inválido de slug público '%s'. Use apenas letras minúsculas, dígitos e hífens."
                            .formatted(trimmed)
            );
        }
        value = trimmed;
    }

    public static CampaignSlug of(String existingSlug) {
        return new CampaignSlug(existingSlug);
    }

    public static CampaignSlug generate(String campaignName) {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        return fromName(campaignName, suffix);
    }

    public static CampaignSlug fromName(String campaignName, String uniqueSuffix) {
        String baseSlug = slugifySegment(campaignName, "O nome da campanha deve conter letras ou números para gerar o slug.");
        if (baseSlug.length() > MAX_BASE_LENGTH) {
            baseSlug = trimTrailingHyphens(baseSlug.substring(0, MAX_BASE_LENGTH));
        }
        String cleanSuffix = slugifySegment(uniqueSuffix, "O sufixo único do slug é obrigatório.");
        return new CampaignSlug(baseSlug + "-" + cleanSuffix);
    }

    private static String slugifySegment(String raw, String errorMessage) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(errorMessage);
        }
        String withoutAccents = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        String slug = withoutAccents.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-");
        slug = trimLeadingAndTrailingHyphens(slug);
        if (slug.isBlank()) {
            throw new DomainException(errorMessage);
        }
        return slug;
    }

    private static String trimLeadingAndTrailingHyphens(String input) {
        int start = 0;
        int end = input.length();
        while (start < end && input.charAt(start) == '-') {
            start++;
        }
        while (end > start && input.charAt(end - 1) == '-') {
            end--;
        }
        return input.substring(start, end);
    }

    private static String trimTrailingHyphens(String input) {
        int end = input.length();
        while (end > 0 && input.charAt(end - 1) == '-') {
            end--;
        }
        return input.substring(0, end);
    }

    @Override
    public String toString() {
        return value;
    }
}
