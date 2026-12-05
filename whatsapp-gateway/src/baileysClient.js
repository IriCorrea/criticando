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

export async function createBaileysGateway({ config, logger }) {
  fs.mkdirSync(config.sessionDir, { recursive: true });

  let socket = null;
  let connected = false;
  let latestQr = null;
  let stopped = false;

  async function connect() {
    if (stopped) {
      return;
    }

    const { state, saveCreds } = await useMultiFileAuthState(config.sessionDir);
    const { version } = await fetchLatestBaileysVersion();

    socket = makeWASocket({
      version,
      auth: state,
      printQRInTerminal: false,
      logger: logger.child({ module: 'baileys' }),
      markOnlineOnConnect: false,
      syncFullHistory: false
    });

    socket.ev.on('creds.update', saveCreds);

    socket.ev.on('connection.update', (update) => {
      const { connection, lastDisconnect, qr } = update;

      if (qr) {
        latestQr = qr;
        logger.info('Novo QR Code disponível para pareamento do WhatsApp.');
        qrcodeTerminal.generate(qr, { small: true });
      }

      if (connection === 'open') {
        connected = true;
        latestQr = null;
        logger.info({ sessionDir: config.sessionDir }, 'Conexão Baileys estabelecida (READY).');
      } else if (connection === 'close') {
        connected = false;
        const statusCode = new Boom(lastDisconnect?.error)?.output?.statusCode;
        const loggedOut = statusCode === DisconnectReason.loggedOut;

        logger.warn({ statusCode, loggedOut }, 'Conexão com o WhatsApp encerrada.');
        if (!loggedOut && !stopped) {
          setTimeout(() => {
            connect().catch((err) => logger.error({ err }, 'Erro ao reconectar sessão Baileys.'));
          }, 3000);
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
    async sendSticker(rawTarget, stickerUrl) {
      if (!socket || !connected) {
        throw new Error('Sessão do WhatsApp ainda não está conectada (STARTING).');
      }
      const jid = normalizeWhatsappJid(rawTarget);
      const webpBuffer = await fetchAndConvertSticker(stickerUrl);
      await socket.sendMessage(jid, { sticker: webpBuffer });
    },
    async sendText(rawTarget, text) {
      if (!socket || !connected) {
        throw new Error('Sessão do WhatsApp ainda não está conectada (STARTING).');
      }
      const jid = normalizeWhatsappJid(rawTarget);
      await socket.sendMessage(jid, { text });
    },
    async close() {
      stopped = true;
      connected = false;
      if (socket) {
        socket.end(undefined);
      }
    }
  };
}
