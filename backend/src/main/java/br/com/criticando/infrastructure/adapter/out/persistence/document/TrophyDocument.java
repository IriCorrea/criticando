package br.com.criticando.infrastructure.adapter.out.persistence.document;

public class TrophyDocument {

    private String id;
    private String campaignId;
    private String playerDisplayName;
    private String playerNormalizedKey;
    private String achievementId;
    private String achievementTitle;
    private String achievementDescription;
    private String originalImageUrl;
    private String awardedBy;
    private String awardedAt;

    public TrophyDocument() {
    }

    public TrophyDocument(
            String id,
            String campaignId,
            String playerDisplayName,
            String playerNormalizedKey,
            String achievementId,
            String achievementTitle,
            String achievementDescription,
            String originalImageUrl,
            String awardedBy,
            String awardedAt
    ) {
        this.id = id;
        this.campaignId = campaignId;
        this.playerDisplayName = playerDisplayName;
        this.playerNormalizedKey = playerNormalizedKey;
        this.achievementId = achievementId;
        this.achievementTitle = achievementTitle;
        this.achievementDescription = achievementDescription;
        this.originalImageUrl = originalImageUrl;
        this.awardedBy = awardedBy;
        this.awardedAt = awardedAt;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getCampaignId() {
        return campaignId;
    }

    public void setCampaignId(String campaignId) {
        this.campaignId = campaignId;
    }

    public String getPlayerDisplayName() {
        return playerDisplayName;
    }

    public void setPlayerDisplayName(String playerDisplayName) {
        this.playerDisplayName = playerDisplayName;
    }

    public String getPlayerNormalizedKey() {
        return playerNormalizedKey;
    }

    public void setPlayerNormalizedKey(String playerNormalizedKey) {
        this.playerNormalizedKey = playerNormalizedKey;
    }

    public String getAchievementId() {
        return achievementId;
    }

    public void setAchievementId(String achievementId) {
        this.achievementId = achievementId;
    }

    public String getAchievementTitle() {
        return achievementTitle;
    }

    public void setAchievementTitle(String achievementTitle) {
        this.achievementTitle = achievementTitle;
    }

    public String getAchievementDescription() {
        return achievementDescription;
    }

    public void setAchievementDescription(String achievementDescription) {
        this.achievementDescription = achievementDescription;
    }

    public String getOriginalImageUrl() {
        return originalImageUrl;
    }

    public void setOriginalImageUrl(String originalImageUrl) {
        this.originalImageUrl = originalImageUrl;
    }

    public String getAwardedBy() {
        return awardedBy;
    }

    public void setAwardedBy(String awardedBy) {
        this.awardedBy = awardedBy;
    }

    public String getAwardedAt() {
        return awardedAt;
    }

    public void setAwardedAt(String awardedAt) {
        this.awardedAt = awardedAt;
    }
}
