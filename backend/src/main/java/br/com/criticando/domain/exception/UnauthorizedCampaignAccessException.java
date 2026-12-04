package br.com.criticando.domain.exception;

public class UnauthorizedCampaignAccessException extends DomainException {

    private final String campaignId;
    private final String requesterEmail;

    public UnauthorizedCampaignAccessException(String campaignId, String requesterEmail) {
        super("O narrador '%s' não possui permissão para acessar ou alterar a campanha '%s'."
                .formatted(requesterEmail, campaignId));
        this.campaignId = campaignId;
        this.requesterEmail = requesterEmail;
    }

    public String campaignId() {
        return campaignId;
    }

    public String requesterEmail() {
        return requesterEmail;
    }
}
