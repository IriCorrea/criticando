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
import { fetchAndConvertSticker } from './sticker.js';
import { createBlobSessionStore } from './sessionStore.js';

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
