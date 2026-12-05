package br.com.criticando.domain.exception;

public class TrophyAlreadyAwardedException extends DomainException {

    private final String trophyId;
    private final String campaignId;
    private final String playerDisplayName;
    private final String achievementId;

    public TrophyAlreadyAwardedException(
            String trophyId,
            String campaignId,
            String playerDisplayName,
            String achievementId
    ) {
        super("O jogador '%s' já desbloqueou a conquista '%s' na campanha '%s'."
                .formatted(playerDisplayName, achievementId, campaignId));
        this.trophyId = trophyId;
        this.campaignId = campaignId;
        this.playerDisplayName = playerDisplayName;
        this.achievementId = achievementId;
    }

    public String trophyId() {
        return trophyId;
    }

    public String campaignId() {
        return campaignId;
    }

    public String playerDisplayName() {
        return playerDisplayName;
    }

    public String achievementId() {
        return achievementId;
    }
}
