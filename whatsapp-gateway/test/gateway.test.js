import test from 'node:test';
import assert from 'node:assert/strict';
import sharp from 'sharp';
import { loadConfig } from '../src/config.js';
import { convertToWebpSticker512 } from '../src/sticker.js';
import { normalizeWhatsappJid } from '../src/jid.js';
import { forwardIncomingCommands } from '../src/webhookForwarder.js';
import { createGatewayApp } from '../src/app.js';

test('loadConfig usa /app/session por padrão e exige variáveis sensíveis de ambiente', () => {
  assert.throws(() => loadConfig({}), /WHATSAPP_API_KEY/);

  const cfg = loadConfig({
    WHATSAPP_API_KEY: 'wa-key',
    BACKEND_WEBHOOK_URL: 'http://backend:8080/api/webhooks/whatsapp',
    WEBHOOK_API_KEY: 'wh-key'
  });

  assert.equal(cfg.sessionDir, '/app/session');
  assert.equal(cfg.port, 3001);
});

test('convertToWebpSticker512 converte PNG retangular em WebP 512x512', async () => {
  const samplePng = await sharp({
    create: {
      width: 640,
      height: 320,
      channels: 4,
      background: { r: 200, g: 50, b: 80, alpha: 1 }
    }
  })
    .png()
    .toBuffer();

  const webpSticker = await convertToWebpSticker512(samplePng);
  const metadata = await sharp(webpSticker).metadata();

  assert.equal(metadata.format, 'webp');
  assert.equal(metadata.width, 512);
  assert.equal(metadata.height, 512);
});

test('normalizeWhatsappJid preserva grupos @g.us e normaliza telefones para @s.whatsapp.net', () => {
  assert.equal(normalizeWhatsappJid('120363044918273645@g.us'), '120363044918273645@g.us');
  assert.equal(normalizeWhatsappJid('+55 (11) 98888-7777'), '5511988887777@s.whatsapp.net');
});

test('forwardIncomingCommands encaminha comando !mural ao backend com X-Webhook-Key e ignora mensagens normais', async () => {
  const capturedRequests = [];
  const fakeFetch = async (url, options) => {
    capturedRequests.push({ url, options });
    return { ok: true, status: 200 };
  };

  const forwarded = await forwardIncomingCommands(
    {
      type: 'notify',
      messages: [
        {
          key: { remoteJid: '120363999@g.us', fromMe: false, id: 'm1' },
          message: { conversation: 'Olá grupo!' }
        },
        {
          key: { remoteJid: '120363999@g.us', fromMe: true, id: 'm2' },
          message: { conversation: '!mural' }
        },
        {
          key: { remoteJid: '120363999@g.us', fromMe: false, id: 'm3' },
          message: { extendedTextMessage: { text: '!mural' } }
        }
      ]
    },
    {
      backendWebhookUrl: 'http://backend.internal:8080/api/webhooks/whatsapp',
      webhookApiKey: 'secret-webhook-123',
      fetchImpl: fakeFetch
    }
  );

  assert.equal(forwarded.length, 1);
  assert.equal(capturedRequests.length, 1);
  assert.equal(capturedRequests[0].url, 'http://backend.internal:8080/api/webhooks/whatsapp');
  assert.equal(capturedRequests[0].options.headers['X-Webhook-Key'], 'secret-webhook-123');

  const parsedBody = JSON.parse(capturedRequests[0].options.body);
  assert.equal(parsedBody.chatId, '120363999@g.us');
  assert.equal(parsedBody.text, '!mural');
  assert.equal(parsedBody.fromMe, false);
});

test('createGatewayApp valida X-Api-Key e despacha sticker e texto', async () => {
  const sentCalls = [];
  const fakeGateway = {
    isConnected: () => true,
    getLatestQr: () => null,
    sendSticker: async (to, stickerUrl) => sentCalls.push({ kind: 'sticker', to, stickerUrl }),
    sendText: async (to, text) => sentCalls.push({ kind: 'text', to, text })
  };

  const app = createGatewayApp({
    gateway: fakeGateway,
    whatsappApiKey: 'gateway-secret-key'
  });

  const server = app.listen(0);
  try {
    const { port } = server.address();
    const baseUrl = `http://127.0.0.1:${port}`;

    const liveRes = await fetch(`${baseUrl}/livez`);
    assert.equal(liveRes.status, 200);

    const unauthRes = await fetch(`${baseUrl}/health`);
    assert.equal(unauthRes.status, 401);

    const healthRes = await fetch(`${baseUrl}/health`, {
      headers: { 'X-Api-Key': 'gateway-secret-key' }
    });
    assert.equal(healthRes.status, 200);
    const healthJson = await healthRes.json();
    assert.equal(healthJson.status, 'READY');

    const stickerRes = await fetch(`${baseUrl}/api/messages/sticker`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'X-Api-Key': 'gateway-secret-key'
      },
      body: JSON.stringify({
        to: '120363123@g.us',
        stickerUrl: 'https://media.example.test/sticker.webp'
      })
    });
    assert.equal(stickerRes.status, 200);

    const textRes = await fetch(`${baseUrl}/api/messages/text`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'X-Api-Key': 'gateway-secret-key'
      },
      body: JSON.stringify({
        to: '120363123@g.us',
        text: 'Conquista desbloqueada!'
      })
    });
    assert.equal(textRes.status, 200);

    assert.equal(sentCalls.length, 2);
    assert.equal(sentCalls[0].kind, 'sticker');
    assert.equal(sentCalls[1].kind, 'text');
  } finally {
    server.close();
  }
});
