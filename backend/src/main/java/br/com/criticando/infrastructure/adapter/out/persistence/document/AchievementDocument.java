package br.com.criticando.infrastructure.adapter.out.persistence.document;

public class AchievementDocument {

    private String id;
    private String scope;
    private String title;
    private String description;
    private String originalImageUrl;
    private String stickerWebpUrl;
    private String createdBy;

    public AchievementDocument() {
    }

    public AchievementDocument(
            String id,
            String scope,
            String title,
            String description,
            String originalImageUrl,
            String stickerWebpUrl,
            String createdBy
    ) {
        this.id = id;
        this.scope = scope;
        this.title = title;
        this.description = description;
        this.originalImageUrl = originalImageUrl;
        this.stickerWebpUrl = stickerWebpUrl;
        this.createdBy = createdBy;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getScope() {
        return scope;
    }

    public void setScope(String scope) {
        this.scope = scope;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getOriginalImageUrl() {
        return originalImageUrl;
    }

    public void setOriginalImageUrl(String originalImageUrl) {
        this.originalImageUrl = originalImageUrl;
    }

    public String getStickerWebpUrl() {
        return stickerWebpUrl;
    }

    public void setStickerWebpUrl(String stickerWebpUrl) {
        this.stickerWebpUrl = stickerWebpUrl;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }
}
