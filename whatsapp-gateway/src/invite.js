const DIRECT_JID_REGEX = /^([^@\s]+)@(g\.us|s\.whatsapp\.net)$/i;
const INVITE_CODE_REGEX = /^[A-Za-z0-9_-]{10,64}$/;

export class GroupInviteError extends Error {
  constructor(code, message, statusCode = 400, details = undefined) {
    super(message);
    this.name = 'GroupInviteError';
    this.code = code;
    this.statusCode = statusCode;
    if (details !== undefined) {
      this.details = details;
    }
  }
}

export function normalizeBaileysUserJid(rawJid) {
  if (typeof rawJid !== 'string') {
    return '';
  }
  const trimmed = rawJid.trim();
  if (!trimmed) {
    return '';
  }
  const atIndex = trimmed.indexOf('@');
  if (atIndex === -1) {
    return trimmed.toLowerCase();
  }
  const localPart = trimmed.slice(0, atIndex).split(':')[0].trim();
  const domainPart = trimmed.slice(atIndex + 1).trim().toLowerCase();
  return `${localPart}@${domainPart}`;
}

export function parseGroupInviteInput(rawInput) {
  if (typeof rawInput !== 'string') {
    throw new GroupInviteError(
      'INVALID_GROUP_INVITE',
      'Informe um link de convite (https://chat.whatsapp.com/...), código de convite ou JID válido.',
      400
    );
  }

  const trimmed = rawInput.trim();
  if (!trimmed) {
    throw new GroupInviteError(
      'INVALID_GROUP_INVITE',
      'Informe um link de convite (https://chat.whatsapp.com/...), código de convite ou JID válido.',
      400
    );
  }

  const jidMatch = DIRECT_JID_REGEX.exec(trimmed);
  if (jidMatch) {
    return {
      type: 'jid',
      groupJid: `${jidMatch[1]}@${jidMatch[2].toLowerCase()}`,
      inviteCode: null
    };
  }

  const looksLikeUrl =
    /^https?:\/\//i.test(trimmed) ||
    /^(www\.)?chat\.whatsapp\.com\//i.test(trimmed) ||
    trimmed.includes('://') ||
    trimmed.includes('/');

  if (looksLikeUrl) {
    const candidateUrl = /^https?:\/\//i.test(trimmed) ? trimmed : `https://${trimmed}`;
    let parsedUrl;
    try {
      parsedUrl = new URL(candidateUrl);
    } catch {
      throw new GroupInviteError(
        'INVALID_GROUP_INVITE',
        'URL de convite do WhatsApp inválida. Use o formato https://chat.whatsapp.com/<codigo>.',
        400
      );
    }

    const host = parsedUrl.hostname.toLowerCase();
    if (host !== 'chat.whatsapp.com' && host !== 'www.chat.whatsapp.com') {
      throw new GroupInviteError(
        'INVALID_GROUP_INVITE',
        'A URL informada não é um link de convite do WhatsApp (chat.whatsapp.com).',
        400
      );
    }

    const segments = parsedUrl.pathname
      .split('/')
      .map((segment) => segment.trim())
      .filter(Boolean);

    const code =
      segments.length >= 2 && segments[0].toLowerCase() === 'invite'
        ? segments[1]
        : segments[0];

    if (!code || !INVITE_CODE_REGEX.test(code)) {
      throw new GroupInviteError(
        'INVALID_GROUP_INVITE',
        'Não foi possível extrair um código de convite válido da URL informada.',
        400
      );
    }

    return {
      type: 'invite',
      groupJid: null,
      inviteCode: code
    };
  }

  if (INVITE_CODE_REGEX.test(trimmed)) {
    return {
      type: 'invite',
      groupJid: null,
      inviteCode: trimmed
    };
  }

  throw new GroupInviteError(
    'INVALID_GROUP_INVITE',
    'Formato inválido. Informe um link https://chat.whatsapp.com/<codigo>, um código de convite ou um JID (... @g.us).',
    400
  );
}
