import fs from 'node:fs';
import { Boom } from '@hapi/boom';
import makeWASocket, {
  DisconnectReason,
  fetchLatestBaileysVersion,
  useMultiFileAuthState
} from '@whiskeysockets/baileys';
import qrcodeTerminal from 'qrcode-terminal';
import { forwardIncomingCommands } from './webhookForwarder.js';
import { normalizeWhatsappJid } from './jid.js';
import {
  GroupInviteError,
  normalizeBaileysUserJid,
  parseGroupInviteInput
} from './invite.js';
import { fetchAndConvertSticker } from './sticker.js';
import { createBlobSessionStore } from './sessionStore.js';

function extractBaileysStatusCode(err) {
  if (!err) {
    return null;
  }
  const candidates = [err?.output?.statusCode, err?.data, err?.statusCode];
  for (const candidate of candidates) {
    if (typeof candidate === 'number' && Number.isFinite(candidate)) {
      return candidate;
    }
    if (typeof candidate === 'string' && /^\d+$/.test(candidate)) {
      return Number(candidate);
    }
  }
  return null;
}

function isSelfMemberOfGroup(info, user) {
  if (!Array.isArray(info?.participants) || !user) {
    return false;
  }
  const selfIds = new Set(
    [normalizeBaileysUserJid(user.id), normalizeBaileysUserJid(user.lid)].filter(Boolean)
  );
  if (selfIds.size === 0) {
    return false;
  }

  return info.participants.some((participant) => {
    const participantIds = [
      normalizeBaileysUserJid(participant?.id),
      normalizeBaileysUserJid(participant?.phoneNumber),
      normalizeBaileysUserJid(participant?.lid)
    ].filter(Boolean);
    return participantIds.some((id) => selfIds.has(id));
  });
}

export async function resolveGroupInviteWithSocket({
  socket,
  connected,
  latestQr = null,
  input,
  logger
}) {
  if (!socket || !connected) {
    const currentState = latestQr ? 'QR_PENDING' : 'STARTING';
    throw new GroupInviteError(
      'WHATSAPP_NOT_READY',
      `Sessão do WhatsApp não está pronta (${currentState}). Conecte/pareie o WhatsApp antes de resolver convites de grupo.`,
      409
    );
  }

  const parsed = parseGroupInviteInput(input);
  if (parsed.type === 'jid') {
    return {
      groupJid: parsed.groupJid,
      subject: null,
      inviteCode: null,
      alreadyMember: true
    };
  }

  const { inviteCode } = parsed;
  let info;
  try {
    info = await socket.groupGetInviteInfo(inviteCode);
  } catch (err) {
    const statusCode = extractBaileysStatusCode(err);
    const errMsg = String(err?.message || '').toLowerCase();
    logger?.warn?.({ err, statusCode, inviteCode }, 'Falha ao consultar metadados do convite de grupo.');

    if (
      statusCode === 400 ||
      statusCode === 404 ||
      statusCode === 410 ||
      errMsg.includes('item-not-found') ||
      errMsg.includes('gone') ||
      errMsg.includes('not-acceptable') ||
      errMsg.includes('bad-request') ||
      errMsg.includes('invalid') ||
      errMsg.includes('revoked') ||
      errMsg.includes('expired')
    ) {
      throw new GroupInviteError(
        'INVALID_GROUP_INVITE',
        'Link ou código de convite inválido, revogado ou expirado.',
        400
      );
    }

    throw new GroupInviteError(
      'WHATSAPP_GROUP_RESOLVE_ERROR',
      err?.message || 'Não foi possível consultar os metadados do grupo no WhatsApp.',
      502
    );
  }

  let groupJid = typeof info?.id === 'string' && info.id.trim() ? info.id.trim() : null;
  const subject =
    typeof info?.subject === 'string' && info.subject.trim() ? info.subject.trim() : null;
  let alreadyMember = isSelfMemberOfGroup(info, socket.user);

  if (!alreadyMember) {
    try {
      const acceptedJid = await socket.groupAcceptInvite(inviteCode);
      if (typeof acceptedJid === 'string' && acceptedJid.includes('@')) {
        groupJid = acceptedJid.trim();
      } else if (!acceptedJid && info?.joinApprovalMode) {
        throw new GroupInviteError(
          'GROUP_APPROVAL_REQUIRED',
          'Este grupo exige aprovação de um administrador. A solicitação foi enviada; aprove a entrada do bot no WhatsApp e valide novamente.',
          409,
          { groupJid, subject, inviteCode }
        );
      }
    } catch (err) {
      if (err instanceof GroupInviteError) {
        throw err;
      }

      const statusCode = extractBaileysStatusCode(err);
      const errMsg = String(err?.message || '').toLowerCase();
      logger?.warn?.({ err, statusCode, inviteCode }, 'Falha ao aceitar convite de grupo no WhatsApp.');

      if (statusCode === 409 || errMsg.includes('already') || errMsg.includes('conflict')) {
        alreadyMember = true;
      } else if (
        statusCode === 403 ||
        errMsg.includes('not-authorized') ||
        errMsg.includes('forbidden') ||
        errMsg.includes('approval') ||
        errMsg.includes('admin')
      ) {
        throw new GroupInviteError(
          'GROUP_APPROVAL_REQUIRED',
          'Este grupo exige aprovação de um administrador ou restringe a entrada por link. Aprove a entrada do bot no WhatsApp e tente novamente.',
          409,
          { groupJid, subject, inviteCode }
        );
      } else if (
        statusCode === 400 ||
        statusCode === 404 ||
        statusCode === 410 ||
        errMsg.includes('item-not-found') ||
        errMsg.includes('gone') ||
        errMsg.includes('revoked') ||
        errMsg.includes('expired')
      ) {
        throw new GroupInviteError(
          'INVALID_GROUP_INVITE',
          'Link ou código de convite inválido, revogado ou expirado.',
          400
        );
      } else {
        throw new GroupInviteError(
          'WHATSAPP_GROUP_RESOLVE_ERROR',
          err?.message || 'Não foi possível entrar no grupo do WhatsApp pelo convite informado.',
          502
        );
      }
    }
  }

  if (!groupJid) {
    throw new GroupInviteError(
      'WHATSAPP_GROUP_RESOLVE_ERROR',
      'O WhatsApp não retornou o identificador (JID) do grupo para este convite.',
      502
    );
  }

  return {
    groupJid,
    subject,
    inviteCode,
    alreadyMember
  };
}

export async function createBaileysGateway({ config, logger, sessionStore }) {
  fs.mkdirSync(config.sessionDir, { recursive: true });

  const resolvedSessionStore =
    sessionStore || createBlobSessionStore({ config, logger });

  try {
    await resolvedSessionStore.restoreToDir(config.sessionDir);
  } catch (err) {
    logger.error(
      { err, sessionDir: config.sessionDir },
      'Erro ao restaurar sessão do WhatsApp do Azure Blob Storage; seguindo com sessão local.'
    );
  }

  let socket = null;
  let connected = false;
  let latestQr = null;
  let qrUpdatedAt = null;
  let stopped = false;
  let reconnectTimer = null;

  function scheduleReconnect(delayMs = 3000) {
    if (stopped || reconnectTimer) {
      return;
    }
    reconnectTimer = setTimeout(() => {
      reconnectTimer = null;
      connect().catch((err) => logger.error({ err }, 'Erro ao reconectar sessão Baileys.'));
    }, delayMs);
  }

  async function connect() {
    if (stopped) {
      return;
    }

    const { state, saveCreds } = await useMultiFileAuthState(config.sessionDir);
    const originalKeysSet = state.keys.set.bind(state.keys);
    state.keys.set = async (data) => {
      await originalKeysSet(data);
      resolvedSessionStore.scheduleSync(config.sessionDir);
    };

    const persistedSaveCreds = async () => {
      await saveCreds();
      resolvedSessionStore.scheduleSync(config.sessionDir);
    };

    const { version } = await fetchLatestBaileysVersion();

    socket = makeWASocket({
      version,
      auth: state,
      printQRInTerminal: false,
      logger: logger.child({ module: 'baileys' }),
      markOnlineOnConnect: false,
      syncFullHistory: false
    });

    socket.ev.on('creds.update', () => {
      persistedSaveCreds().catch((err) => {
        logger.error({ err }, 'Erro ao salvar credenciais Baileys.');
      });
    });

    socket.ev.on('connection.update', async (update) => {
      const { connection, lastDisconnect, qr } = update;

      if (qr) {
        connected = false;
        latestQr = qr;
        qrUpdatedAt = new Date().toISOString();
        logger.info('Novo QR Code disponível para pareamento do WhatsApp (QR_PENDING).');
        qrcodeTerminal.generate(qr, { small: true });
      }

      if (connection === 'open') {
        connected = true;
        latestQr = null;
        qrUpdatedAt = null;
        logger.info({ sessionDir: config.sessionDir }, 'Conexão Baileys estabelecida (READY).');
        try {
          await resolvedSessionStore.flushSync(config.sessionDir);
        } catch (err) {
          logger.error({ err }, 'Erro ao persistir sessão recém-conectada no Azure Blob Storage.');
        }
      } else if (connection === 'close') {
        connected = false;
        const statusCode = new Boom(lastDisconnect?.error)?.output?.statusCode;
        const loggedOut = statusCode === DisconnectReason.loggedOut;

        logger.warn({ statusCode, loggedOut }, 'Conexão com o WhatsApp encerrada.');

        if (loggedOut) {
          latestQr = null;
          qrUpdatedAt = null;
          try {
            await resolvedSessionStore.clearSession(config.sessionDir);
          } catch (err) {
            logger.error({ err }, 'Erro ao limpar sessão desconectada no Azure Blob Storage.');
          }
          if (!stopped) {
            scheduleReconnect(2000);
          }
        } else if (!stopped) {
          try {
            await resolvedSessionStore.flushSync(config.sessionDir);
          } catch (err) {
            logger.error({ err }, 'Erro ao sincronizar sessão antes da reconexão.');
          }
          scheduleReconnect(3000);
        }
      }
    });

    socket.ev.on('messages.upsert', async (upsertEvent) => {
      await forwardIncomingCommands(upsertEvent, {
        backendWebhookUrl: config.backendWebhookUrl,
        webhookApiKey: config.webhookApiKey,
        logger
      });
    });
  }

  await connect();

  return {
    isConnected() {
      return connected;
    },
    getLatestQr() {
      return latestQr;
    },
    getQrUpdatedAt() {
      return qrUpdatedAt;
    },
    getStatus() {
      if (connected) {
        return 'READY';
      }
      if (latestQr) {
        return 'QR_PENDING';
      }
      return 'STARTING';
    },
    async resolveGroupInvite(input) {
      return resolveGroupInviteWithSocket({
        socket,
        connected,
        latestQr,
        input,
        logger
      });
    },
    async sendSticker(rawTarget, stickerUrl) {
      if (!socket || !connected) {
        throw new Error(`Sessão do WhatsApp ainda não está conectada (${latestQr ? 'QR_PENDING' : 'STARTING'}).`);
      }
      const jid = normalizeWhatsappJid(rawTarget);
      const webpBuffer = await fetchAndConvertSticker(stickerUrl);
      await socket.sendMessage(jid, { sticker: webpBuffer });
    },
    async sendText(rawTarget, text) {
      if (!socket || !connected) {
        throw new Error(`Sessão do WhatsApp ainda não está conectada (${latestQr ? 'QR_PENDING' : 'STARTING'}).`);
      }
      const jid = normalizeWhatsappJid(rawTarget);
      await socket.sendMessage(jid, { text });
    },
    async close() {
      stopped = true;
      connected = false;
      if (reconnectTimer) {
        clearTimeout(reconnectTimer);
        reconnectTimer = null;
      }
      try {
        await resolvedSessionStore.flushSync(config.sessionDir);
      } catch (err) {
        logger.error({ err }, 'Erro ao sincronizar sessão no encerramento do gateway.');
      }
      if (socket) {
        socket.end(undefined);
      }
    }
  };
}
