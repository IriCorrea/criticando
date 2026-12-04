package br.com.criticando.infrastructure.adapter.out.persistence.document;

public class CampaignDocument {

    private String id;
    private String narratorEmail;
    private String name;
    private String publicSlug;
    private String whatsappTarget;
    private String createdAt;

    public CampaignDocument() {
    }

    public CampaignDocument(
            String id,
            String narratorEmail,
            String name,
            String publicSlug,
            String whatsappTarget,
            String createdAt
    ) {
        this.id = id;
        this.narratorEmail = narratorEmail;
        this.name = name;
        this.publicSlug = publicSlug;
        this.whatsappTarget = whatsappTarget;
        this.createdAt = createdAt;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getNarratorEmail() {
        return narratorEmail;
    }

    public void setNarratorEmail(String narratorEmail) {
        this.narratorEmail = narratorEmail;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getPublicSlug() {
        return publicSlug;
    }

    public void setPublicSlug(String publicSlug) {
        this.publicSlug = publicSlug;
    }

    public String getWhatsappTarget() {
        return whatsappTarget;
    }

    public void setWhatsappTarget(String whatsappTarget) {
        this.whatsappTarget = whatsappTarget;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }
}
