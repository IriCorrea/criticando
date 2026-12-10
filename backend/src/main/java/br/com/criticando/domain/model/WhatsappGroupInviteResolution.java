package br.com.criticando.domain.model;

import br.com.criticando.domain.exception.DomainException;

public record WhatsappGroupInviteResolution(
        String groupJid,
        String subject,
        String inviteCode,
        boolean alreadyMember
) {

    public WhatsappGroupInviteResolution {
        if (groupJid == null || groupJid.isBlank()) {
            throw new DomainException("O JID do grupo resolvido é obrigatório.");
        }
        groupJid = groupJid.trim();
        subject = (subject == null || subject.isBlank()) ? null : subject.trim();
        inviteCode = (inviteCode == null || inviteCode.isBlank()) ? null : inviteCode.trim();
    }
}
