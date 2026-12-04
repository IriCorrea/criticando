import crypto from 'node:crypto';
import express from 'express';

function safeEquals(provided, expected) {
  if (!provided || !expected) {
    return false;
  }
  const a = Buffer.from(provided.trim(), 'utf8');
  const b = Buffer.from(expected.trim(), 'utf8');
  if (a.length !== b.length) {
    return false;
  }
  return crypto.timingSafeEqual(a, b);
}

export function createGatewayApp({ gateway, whatsappApiKey, logger }) {
  const app = express();
  app.disable('x-powered-by');
  app.use(express.json({ limit: '2mb' }));

  app.get('/livez', (_req, res) => {
    res.status(200).json({ alive: true });
  });

  app.use((req, res, next) => {
    const provided = req.header('X-Api-Key') || req.header('apikey') || '';
    if (!safeEquals(provided, whatsappApiKey)) {
      return res.status(401).json({
        error: 'UNAUTHORIZED',
        message: 'Chave X-Api-Key ausente ou inválida.'
      });
    }
    return next();
  });

  app.get('/health', (_req, res) => {
    const connected = Boolean(gateway.isConnected());
    res.status(200).json({
      status: connected ? 'READY' : 'STARTING',
      connected,
      qrAvailable: Boolean(gateway.getLatestQr())
    });
  });

  app.get('/api/session/qr', (_req, res) => {
    const qr = gateway.getLatestQr();
    res.status(200).json({
      connected: Boolean(gateway.isConnected()),
      qr: qr || null
    });
  });

  const handleSticker = async (req, res) => {
    const target = req.body?.to || req.body?.number;
    const stickerUrl = req.body?.stickerUrl || req.body?.sticker;

    if (!target || !stickerUrl) {
      return res.status(400).json({
        error: 'BAD_REQUEST',
        message: 'Os campos "to" e "stickerUrl" são obrigatórios.'
      });
    }

    try {
      await gateway.sendSticker(target, stickerUrl);
      return res.status(200).json({ sent: true, type: 'sticker' });
    } catch (err) {
      logger?.error?.({ err, target }, 'Erro ao enviar Sticker WebP 512x512 no WhatsApp.');
      return res.status(502).json({
        error: 'WHATSAPP_DELIVERY_ERROR',
        message: err.message || 'Falha ao enviar figurinha no WhatsApp.'
      });
    }
  };

  const handleText = async (req, res) => {
    const target = req.body?.to || req.body?.number;
    const text = req.body?.text;

    if (!target || !text) {
      return res.status(400).json({
        error: 'BAD_REQUEST',
        message: 'Os campos "to" e "text" são obrigatórios.'
      });
    }

    try {
      await gateway.sendText(target, text);
      return res.status(200).json({ sent: true, type: 'text' });
    } catch (err) {
      logger?.error?.({ err, target }, 'Erro ao enviar mensagem textual no WhatsApp.');
      return res.status(502).json({
        error: 'WHATSAPP_DELIVERY_ERROR',
        message: err.message || 'Falha ao enviar mensagem de texto no WhatsApp.'
      });
    }
  };

  app.post('/api/messages/sticker', handleSticker);
  app.post('/message/sendSticker/:instance', handleSticker);

  app.post('/api/messages/text', handleText);
  app.post('/message/sendText/:instance', handleText);

  return app;
}
