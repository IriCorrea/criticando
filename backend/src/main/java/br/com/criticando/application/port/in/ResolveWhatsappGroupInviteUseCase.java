package br.com.criticando.application.port.in;

import br.com.criticando.domain.model.WhatsappGroupInviteResolution;

public interface ResolveWhatsappGroupInviteUseCase {

    WhatsappGroupInviteResolution resolveGroupInvite(String inviteInput);
}
