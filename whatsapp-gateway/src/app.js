import crypto from 'node:crypto';
import express from 'express';
import QRCode from 'qrcode';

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

function extractAuthToken(req) {
  const directHeader =
    req.header('X-Api-Key') ||
    req.header('apikey') ||
    req.header('x-gateway-token');
  if (directHeader && directHeader.trim()) {
    return directHeader.trim();
  }

  const authHeader = req.header('Authorization') || '';
  const match = /^Bearer\s+(.+)$/i.exec(authHeader.trim());
  return match ? match[1].trim() : '';
}

function resolveGatewayStatus(gateway) {
  if (typeof gateway.getStatus === 'function') {
    return gateway.getStatus();
  }
  if (gateway.isConnected()) {
    return 'READY';
  }
  return gateway.getLatestQr() ? 'QR_PENDING' : 'STARTING';
}

export function createGatewayApp({ gateway, whatsappApiKey, gatewayToken, logger }) {
  const app = express();
  app.disable('x-powered-by');
  app.use(express.json({ limit: '2mb' }));

  const validTokens = [whatsappApiKey, gatewayToken].filter(
    (token) => typeof token === 'string' && token.trim().length > 0
  );

  app.get('/livez', (_req, res) => {
    res.status(200).json({ alive: true });
  });

  app.use((req, res, next) => {
    const provided = extractAuthToken(req);
    const authorized = validTokens.some((expected) => safeEquals(provided, expected));
    if (!authorized) {
      return res.status(401).json({
        error: 'UNAUTHORIZED',
        message: 'Credencial ausente ou inválida. Envie X-Api-Key, x-gateway-token ou Authorization: Bearer.'
      });
    }
    return next();
  });

  app.get('/health', (_req, res) => {
    const connected = Boolean(gateway.isConnected());
    const qr = gateway.getLatestQr();
    const status = resolveGatewayStatus(gateway);
    const qrUpdatedAt =
      typeof gateway.getQrUpdatedAt === 'function' ? gateway.getQrUpdatedAt() : null;

    res.set('Cache-Control', 'no-store');
    res.status(200).json({
      status,
      connected,
      qrAvailable: Boolean(!connected && qr),
      qrUpdatedAt: connected ? null : qrUpdatedAt || null
    });
  });

  const handleQrPng = async (_req, res) => {
    res.set('Cache-Control', 'no-store');

    if (gateway.isConnected()) {
      return res.status(409).json({
        status: 'READY',
        connected: true,
        qrAvailable: false,
        message: 'WhatsApp já está conectado. Nenhum QR Code pendente.'
      });
    }

    const qr = gateway.getLatestQr();
    if (!qr) {
      res.set('X-Whatsapp-Status', resolveGatewayStatus(gateway));
      return res.status(204).end();
    }

    try {
      const pngBuffer = await QRCode.toBuffer(qr, {
        type: 'png',
        width: 320,
        margin: 2,
        errorCorrectionLevel: 'M'
      });
      res.set('Content-Type', 'image/png');
      res.set('X-Whatsapp-Status', 'QR_PENDING');
      return res.status(200).send(pngBuffer);
    } catch (err) {
      logger?.error?.({ err }, 'Falha ao renderizar PNG do QR Code.');
      return res.status(500).json({
        error: 'QR_RENDER_ERROR',
        message: 'Falha ao gerar imagem PNG do QR Code.'
      });
    }
  };

  const handleQrJsonOrPng = async (req, res) => {
    if (
      String(req.query?.format || '').toLowerCase() === 'png' ||
      req.accepts(['json', 'image/png']) === 'image/png'
    ) {
      return handleQrPng(req, res);
    }

    res.set('Cache-Control', 'no-store');

    if (gateway.isConnected()) {
      return res.status(409).json({
        status: 'READY',
        connected: true,
        qrAvailable: false,
        qr: null,
        qrDataUrl: null,
        updatedAt: null,
        message: 'WhatsApp já está conectado. Nenhum QR Code pendente.'
      });
    }

    const qr = gateway.getLatestQr();
    const updatedAt =
      typeof gateway.getQrUpdatedAt === 'function' ? gateway.getQrUpdatedAt() : null;

    if (!qr) {
      return res.status(202).json({
        status: resolveGatewayStatus(gateway),
        connected: false,
        qrAvailable: false,
        qr: null,
        qrDataUrl: null,
        updatedAt: null,
        message: 'QR Code ainda não gerado. Aguarde alguns segundos e consulte novamente.'
      });
    }

    try {
      const qrDataUrl = await QRCode.toDataURL(qr, {
        width: 320,
        margin: 2,
        errorCorrectionLevel: 'M'
      });
      return res.status(200).json({
        status: 'QR_PENDING',
        connected: false,
        qrAvailable: true,
        qr,
        qrDataUrl,
        updatedAt: updatedAt || null
      });
    } catch (err) {
      logger?.error?.({ err }, 'Falha ao gerar Data URL do QR Code.');
      return res.status(500).json({
        error: 'QR_RENDER_ERROR',
        message: 'Falha ao gerar QR Code em base64.'
      });
    }
  };

  app.get('/qr.png', handleQrPng);
  app.get('/qr', handleQrJsonOrPng);
  app.get('/api/session/qr', handleQrJsonOrPng);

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

  app.use((req, res) => {
    res.status(404).json({
      error: 'ROUTE_NOT_FOUND',
      message: `Rota não encontrada no whatsapp-gateway: ${req.method} ${req.originalUrl}`
    });
  });

  return app;
}
