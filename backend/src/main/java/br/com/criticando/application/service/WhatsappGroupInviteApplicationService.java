package br.com.criticando.application.service;

import br.com.criticando.application.port.in.ResolveWhatsappGroupInviteUseCase;
import br.com.criticando.application.port.out.WhatsappGatewayPort;
import br.com.criticando.domain.exception.DomainException;
import br.com.criticando.domain.model.WhatsappGroupInviteResolution;

import java.util.Objects;

public class WhatsappGroupInviteApplicationService implements ResolveWhatsappGroupInviteUseCase {

    private final WhatsappGatewayPort whatsappGatewayPort;

    public WhatsappGroupInviteApplicationService(WhatsappGatewayPort whatsappGatewayPort) {
        this.whatsappGatewayPort = Objects.requireNonNull(whatsappGatewayPort, "whatsappGatewayPort é obrigatório.");
    }

    @Override
    public WhatsappGroupInviteResolution resolveGroupInvite(String inviteInput) {
        if (inviteInput == null || inviteInput.isBlank()) {
            throw new DomainException("Informe um link de convite, código do grupo ou JID válido do WhatsApp.");
        }
        return whatsappGatewayPort.resolveGroupInvite(inviteInput.trim());
    }
}
