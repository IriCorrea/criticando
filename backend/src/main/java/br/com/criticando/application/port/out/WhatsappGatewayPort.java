package br.com.criticando.application.port.out;

import br.com.criticando.domain.exception.DomainException;
import br.com.criticando.domain.model.WhatsappGroupInviteResolution;

public interface WhatsappGatewayPort {

    void sendSticker(String whatsappTarget, String stickerWebpUrl);

    void sendTextMessage(String whatsappTarget, String message);

    default WhatsappGroupInviteResolution resolveGroupInvite(String inviteInput) {
        throw new DomainException("Resolução de convite de grupo do WhatsApp não configurada neste ambiente.");
    }
}
