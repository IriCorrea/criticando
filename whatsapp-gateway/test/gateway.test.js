import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import { Readable } from 'node:stream';
import sharp from 'sharp';
import { loadConfig } from '../src/config.js';
import { convertToWebpSticker512 } from '../src/sticker.js';
import { normalizeWhatsappJid } from '../src/jid.js';
import { forwardIncomingCommands } from '../src/webhookForwarder.js';
import { createGatewayApp } from '../src/app.js';
import { createBlobSessionStore } from '../src/sessionStore.js';
import { GroupInviteError, parseGroupInviteInput } from '../src/invite.js';
import { resolveGroupInviteWithSocket } from '../src/baileysClient.js';

function createInMemoryContainerClient(initialBlobs = {}) {
  const blobs = new Map(
    Object.entries(initialBlobs).map(([name, value]) => [
      name,
      Buffer.isBuffer(value) ? value : Buffer.from(String(value), 'utf8')
    ])
  );
  const uploadCalls = [];
  const deleteCalls = [];

  return {
    blobs,
    uploadCalls,
    deleteCalls,
    async *listBlobsFlat() {
      for (const name of blobs.keys()) {
        yield { name };
      }
    },
    getBlockBlobClient(name) {
      return {
        async download() {
          const data = blobs.get(name);
          if (!data) {
            const err = new Error('BlobNotFound');
            err.statusCode = 404;
            throw err;
          }
          return {
            readableStreamBody: Readable.from([data])
          };
        },
        async uploadData(buffer) {
          uploadCalls.push(name);
          blobs.set(name, Buffer.from(buffer));
        }
      };
    },
    async deleteBlob(name) {
      deleteCalls.push(name);
      if (!blobs.has(name)) {
        const err = new Error('BlobNotFound');
        err.statusCode = 404;
        throw err;
      }
      blobs.delete(name);
    }
  };
}

test('loadConfig usa /app/session e whatsapp-session por padrão e exige variáveis sensíveis de ambiente', () => {
  assert.throws(() => loadConfig({}), /WHATSAPP_API_KEY/);

  const cfg = loadConfig({
    WHATSAPP_API_KEY: 'wa-key',
    BACKEND_WEBHOOK_URL: 'http://backend:8080/api/webhooks/whatsapp',
    WEBHOOK_API_KEY: 'wh-key',
    STORAGE_BLOB_ENDPOINT: 'https://stcriticando01.blob.core.windows.net/',
    AZURE_CLIENT_ID: 'uami-client-id-123'
  });

  assert.equal(cfg.sessionDir, '/app/session');
  assert.equal(cfg.port, 3001);
  assert.equal(cfg.gatewayToken, 'wa-key');
  assert.equal(cfg.sessionBlobContainerName, 'whatsapp-session');
  assert.equal(cfg.storageBlobEndpoint, 'https://stcriticando01.blob.core.windows.net/');
  assert.equal(cfg.azureClientId, 'uami-client-id-123');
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

test('createBlobSessionStore restaura, sincroniza incrementalmente e limpa sessão no Blob Storage', async () => {
  const tmpDir = await fs.mkdtemp(path.join(os.tmpdir(), 'criticando-wa-session-'));
  const fakeContainer = createInMemoryContainerClient({
    'creds.json': '{"me":{"id":"5511999999999:1@s.whatsapp.net"}}',
    'pre-key-1.json': '{"key":1}'
  });

  try {
    const store = createBlobSessionStore({
      config: { sessionBlobContainerName: 'whatsapp-session', sessionSyncDebounceMs: 10 },
      containerClient: fakeContainer
    });

    assert.equal(store.enabled, true);

    const restored = await store.restoreToDir(tmpDir);
    assert.equal(restored, 2);
    assert.equal(
      await fs.readFile(path.join(tmpDir, 'creds.json'), 'utf8'),
      '{"me":{"id":"5511999999999:1@s.whatsapp.net"}}'
    );

    // Sync sem alterações não deve reenviar nada
    const noopSync = await store.flushSync(tmpDir);
    assert.deepEqual(noopSync, { uploaded: 0, deleted: 0 });
    assert.equal(fakeContainer.uploadCalls.length, 0);

    // Atualiza creds.json, adiciona novo arquivo e remove pre-key-1.json
    await fs.writeFile(path.join(tmpDir, 'creds.json'), '{"me":{"id":"updated"}}');
    await fs.writeFile(path.join(tmpDir, 'app-state-sync-key-2.json'), '{"sync":true}');
    await fs.unlink(path.join(tmpDir, 'pre-key-1.json'));

    const deltaSync = await store.flushSync(tmpDir);
    assert.deepEqual(deltaSync, { uploaded: 2, deleted: 1 });
    assert.equal(fakeContainer.blobs.get('creds.json').toString('utf8'), '{"me":{"id":"updated"}}');
    assert.equal(fakeContainer.blobs.has('app-state-sync-key-2.json'), true);
    assert.equal(fakeContainer.blobs.has('pre-key-1.json'), false);

    // Logout limpa local e remoto
    await store.clearSession(tmpDir);
    assert.equal(fakeContainer.blobs.size, 0);
    assert.deepEqual(await fs.readdir(tmpDir), []);
  } finally {
    await fs.rm(tmpDir, { recursive: true, force: true });
  }
});

test('createGatewayApp protege /qr e /qr.png, distingue STARTING/QR_PENDING/READY e despacha sticker e texto', async () => {
  const sentCalls = [];
  const state = {
    connected: false,
    qr: null,
    qrUpdatedAt: null
  };

  const fakeGateway = {
    isConnected: () => state.connected,
    getLatestQr: () => state.qr,
    getQrUpdatedAt: () => state.qrUpdatedAt,
    getStatus: () => (state.connected ? 'READY' : state.qr ? 'QR_PENDING' : 'STARTING'),
    sendSticker: async (to, stickerUrl) => sentCalls.push({ kind: 'sticker', to, stickerUrl }),
    sendText: async (to, text) => sentCalls.push({ kind: 'text', to, text })
  };

  const app = createGatewayApp({
    gateway: fakeGateway,
    whatsappApiKey: 'gateway-secret-key',
    gatewayToken: 'alt-gateway-token'
  });

  const server = app.listen(0);
  try {
    const { port } = server.address();
    const baseUrl = `http://127.0.0.1:${port}`;

    // /livez aberto; /health, /qr e /qr.png exigem autenticação
    assert.equal((await fetch(`${baseUrl}/livez`)).status, 200);
    assert.equal((await fetch(`${baseUrl}/health`)).status, 401);
    assert.equal((await fetch(`${baseUrl}/qr`)).status, 401);
    assert.equal((await fetch(`${baseUrl}/qr.png`)).status, 401);

    // 1. Estado STARTING (sem QR ainda)
    const startingHealth = await fetch(`${baseUrl}/health`, {
      headers: { 'x-gateway-token': 'alt-gateway-token' }
    });
    assert.equal(startingHealth.status, 200);
    assert.equal((await startingHealth.json()).status, 'STARTING');

    const startingQrJson = await fetch(`${baseUrl}/qr`, {
      headers: { Authorization: 'Bearer gateway-secret-key' }
    });
    assert.equal(startingQrJson.status, 202);
    const startingQrBody = await startingQrJson.json();
    assert.equal(startingQrBody.status, 'STARTING');
    assert.equal(startingQrBody.qrAvailable, false);

    const startingQrPng = await fetch(`${baseUrl}/qr.png`, {
      headers: { 'X-Api-Key': 'gateway-secret-key' }
    });
    assert.equal(startingQrPng.status, 204);

    // 2. Estado QR_PENDING (QR gerado)
    state.qr = '2@criticando-test-qr-payload-123456';
    state.qrUpdatedAt = '2026-12-10T14:20:00.000Z';

    const qrHealth = await fetch(`${baseUrl}/health`, {
      headers: { 'X-Api-Key': 'gateway-secret-key' }
    });
    const qrHealthJson = await qrHealth.json();
    assert.equal(qrHealthJson.status, 'QR_PENDING');
    assert.equal(qrHealthJson.qrAvailable, true);
    assert.equal(qrHealthJson.connected, false);

    const qrJsonRes = await fetch(`${baseUrl}/qr`, {
      headers: { 'x-gateway-token': 'gateway-secret-key' }
    });
    assert.equal(qrJsonRes.status, 200);
    const qrJson = await qrJsonRes.json();
    assert.equal(qrJson.status, 'QR_PENDING');
    assert.equal(qrJson.qrAvailable, true);
    assert.equal(qrJson.qr, state.qr);
    assert.match(qrJson.qrDataUrl, /^data:image\/png;base64,/);

    const qrPngRes = await fetch(`${baseUrl}/qr.png`, {
      headers: { Authorization: 'Bearer alt-gateway-token' }
    });
    assert.equal(qrPngRes.status, 200);
    assert.match(qrPngRes.headers.get('content-type') || '', /^image\/png/);
    const pngBytes = Buffer.from(await qrPngRes.arrayBuffer());
    assert.deepEqual(pngBytes.subarray(0, 4), Buffer.from([0x89, 0x50, 0x4e, 0x47]));

    // 3. Estado READY (conectado, QR limpo)
    state.connected = true;
    state.qr = null;
    state.qrUpdatedAt = null;

    const readyHealthRes = await fetch(`${baseUrl}/health`, {
      headers: { 'X-Api-Key': 'gateway-secret-key' }
    });
    assert.equal(readyHealthRes.status, 200);
    assert.equal((await readyHealthRes.json()).status, 'READY');

    const connectedQrRes = await fetch(`${baseUrl}/qr`, {
      headers: { 'X-Api-Key': 'gateway-secret-key' }
    });
    assert.equal(connectedQrRes.status, 409);
    const connectedQrJson = await connectedQrRes.json();
    assert.equal(connectedQrJson.connected, true);
    assert.equal(connectedQrJson.status, 'READY');

    const connectedQrPngRes = await fetch(`${baseUrl}/qr.png`, {
      headers: { 'X-Api-Key': 'gateway-secret-key' }
    });
    assert.equal(connectedQrPngRes.status, 409);

    // 4. Envio de sticker e texto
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

test('GET /health responde 200 com { status, connected, qrAvailable, qrUpdatedAt }, Cache-Control: no-store e não cai em 404', async () => {
  const state = {
    connected: false,
    qr: null,
    qrUpdatedAt: null
  };

  const app = createGatewayApp({
    gateway: {
      isConnected: () => state.connected,
      getLatestQr: () => state.qr,
      getQrUpdatedAt: () => state.qrUpdatedAt,
      getStatus: () => (state.connected ? 'READY' : state.qr ? 'QR_PENDING' : 'STARTING'),
      sendSticker: async () => {},
      sendText: async () => {}
    },
    whatsappApiKey: 'prod-wa-key',
    gatewayToken: 'prod-alt-token'
  });

  const server = app.listen(0);
  try {
    const { port } = server.address();
    const baseUrl = `http://127.0.0.1:${port}`;

    // Sem credencial -> 401 (nunca 404)
    const unauth = await fetch(`${baseUrl}/health`);
    assert.equal(unauth.status, 401);
    assert.equal((await unauth.json()).error, 'UNAUTHORIZED');

    // STARTING com X-Api-Key
    const startingRes = await fetch(`${baseUrl}/health`, {
      headers: { 'X-Api-Key': 'prod-wa-key' }
    });
    assert.equal(startingRes.status, 200);
    assert.equal(startingRes.headers.get('cache-control'), 'no-store');
    assert.deepEqual(await startingRes.json(), {
      status: 'STARTING',
      connected: false,
      qrAvailable: false,
      qrUpdatedAt: null
    });

    // QR_PENDING com x-gateway-token e Authorization Bearer
    state.qr = '2@sample-qr-data';
    state.qrUpdatedAt = '2026-12-10T15:20:00.000Z';

    const qrPendingRes = await fetch(`${baseUrl}/health`, {
      headers: { 'x-gateway-token': 'prod-alt-token' }
    });
    assert.equal(qrPendingRes.status, 200);
    assert.deepEqual(await qrPendingRes.json(), {
      status: 'QR_PENDING',
      connected: false,
      qrAvailable: true,
      qrUpdatedAt: '2026-12-10T15:20:00.000Z'
    });

    // READY com apikey
    state.connected = true;
    state.qr = null;
    state.qrUpdatedAt = null;

    const readyRes = await fetch(`${baseUrl}/health`, {
      headers: { apikey: 'prod-wa-key' }
    });
    assert.equal(readyRes.status, 200);
    assert.deepEqual(await readyRes.json(), {
      status: 'READY',
      connected: true,
      qrAvailable: false,
      qrUpdatedAt: null
    });

    // Rota desconhecida autenticada retorna ROUTE_NOT_FOUND explícito
    const notFoundRes = await fetch(`${baseUrl}/rota-inexistente`, {
      headers: { Authorization: 'Bearer prod-wa-key' }
    });
    assert.equal(notFoundRes.status, 404);
    assert.equal((await notFoundRes.json()).error, 'ROUTE_NOT_FOUND');
  } finally {
    server.close();
  }
});

test('parseGroupInviteInput aceita URLs chat.whatsapp.com, códigos puros e JIDs diretos e rejeita entradas inválidas', () => {
  assert.deepEqual(parseGroupInviteInput('https://chat.whatsapp.com/AbCdEf1234567890_xyz'), {
    type: 'invite',
    groupJid: null,
    inviteCode: 'AbCdEf1234567890_xyz'
  });

  assert.deepEqual(
    parseGroupInviteInput('  https://chat.whatsapp.com/AbCdEf1234567890-xyz/?mode=r_t&foo=bar  '),
    {
      type: 'invite',
      groupJid: null,
      inviteCode: 'AbCdEf1234567890-xyz'
    }
  );

  assert.deepEqual(parseGroupInviteInput('chat.whatsapp.com/invite/ZzYyXx9876543210'), {
    type: 'invite',
    groupJid: null,
    inviteCode: 'ZzYyXx9876543210'
  });

  assert.deepEqual(parseGroupInviteInput('JkLmNoPqRs1234567890'), {
    type: 'invite',
    groupJid: null,
    inviteCode: 'JkLmNoPqRs1234567890'
  });

  assert.deepEqual(parseGroupInviteInput('120363044918273645@G.US'), {
    type: 'jid',
    groupJid: '120363044918273645@g.us',
    inviteCode: null
  });

  assert.deepEqual(parseGroupInviteInput('5511988887777@s.whatsapp.net'), {
    type: 'jid',
    groupJid: '5511988887777@s.whatsapp.net',
    inviteCode: null
  });

  assert.throws(
    () => parseGroupInviteInput('https://example.com/AbCdEf1234567890'),
    (err) => err instanceof GroupInviteError && err.code === 'INVALID_GROUP_INVITE' && err.statusCode === 400
  );
  assert.throws(
    () => parseGroupInviteInput('curto'),
    (err) => err instanceof GroupInviteError && err.code === 'INVALID_GROUP_INVITE' && err.statusCode === 400
  );
  assert.throws(
    () => parseGroupInviteInput('   '),
    (err) => err instanceof GroupInviteError && err.code === 'INVALID_GROUP_INVITE' && err.statusCode === 400
  );
});

test('resolveGroupInviteWithSocket exige READY, entra automaticamente quando não é membro e trata já-membro/aprovação/expirado', async () => {
  // 1. Não conectado -> WHATSAPP_NOT_READY (409)
  await assert.rejects(
    () =>
      resolveGroupInviteWithSocket({
        socket: null,
        connected: false,
        latestQr: '2@qr',
        input: 'https://chat.whatsapp.com/AbCdEf1234567890'
      }),
    (err) => err instanceof GroupInviteError && err.code === 'WHATSAPP_NOT_READY' && err.statusCode === 409
  );

  // 2. JID direto sem chamar Baileys
  let calledGetInfo = false;
  const directResult = await resolveGroupInviteWithSocket({
    socket: {
      groupGetInviteInfo: async () => {
        calledGetInfo = true;
      }
    },
    connected: true,
    input: '120363044918273645@g.us'
  });
  assert.equal(calledGetInfo, false);
  assert.deepEqual(directResult, {
    groupJid: '120363044918273645@g.us',
    subject: null,
    inviteCode: null,
    alreadyMember: true
  });

  // 3. Convite válido onde o bot ainda não é membro -> aceita convite
  const acceptedCodes = [];
  const joinedResult = await resolveGroupInviteWithSocket({
    socket: {
      user: { id: '5511999990000:12@s.whatsapp.net' },
      groupGetInviteInfo: async (code) => ({
        id: '120363555444333@g.us',
        subject: 'Mesa de Baróvia',
        participants: [{ id: '5511888887777@s.whatsapp.net' }]
      }),
      groupAcceptInvite: async (code) => {
        acceptedCodes.push(code);
        return '120363555444333@g.us';
      }
    },
    connected: true,
    input: 'https://chat.whatsapp.com/AbCdEf1234567890?mode=r_t'
  });
  assert.deepEqual(acceptedCodes, ['AbCdEf1234567890']);
  assert.deepEqual(joinedResult, {
    groupJid: '120363555444333@g.us',
    subject: 'Mesa de Baróvia',
    inviteCode: 'AbCdEf1234567890',
    alreadyMember: false
  });

  // 4. Bot já é membro -> não chama groupAcceptInvite
  let acceptCalledForMember = false;
  const memberResult = await resolveGroupInviteWithSocket({
    socket: {
      user: { id: '5511999990000:4@s.whatsapp.net' },
      groupGetInviteInfo: async () => ({
        id: '120363555444333@g.us',
        subject: 'Mesa de Baróvia',
        participants: [{ id: '5511999990000@s.whatsapp.net' }]
      }),
      groupAcceptInvite: async () => {
        acceptCalledForMember = true;
      }
    },
    connected: true,
    input: 'AbCdEf1234567890'
  });
  assert.equal(acceptCalledForMember, false);
  assert.equal(memberResult.alreadyMember, true);
  assert.equal(memberResult.groupJid, '120363555444333@g.us');

  // 5. Grupo com aprovação de admin -> GROUP_APPROVAL_REQUIRED (409)
  await assert.rejects(
    () =>
      resolveGroupInviteWithSocket({
        socket: {
          user: { id: '5511999990000:4@s.whatsapp.net' },
          groupGetInviteInfo: async () => ({
            id: '120363777888999@g.us',
            subject: 'Mesa Fechada',
            joinApprovalMode: true,
            participants: []
          }),
          groupAcceptInvite: async () => null
        },
        connected: true,
        input: 'https://chat.whatsapp.com/ClosedGroupCode1234'
      }),
    (err) => err instanceof GroupInviteError && err.code === 'GROUP_APPROVAL_REQUIRED' && err.statusCode === 409
  );

  // 6. Convite revogado/expirado (410) -> INVALID_GROUP_INVITE (400)
  await assert.rejects(
    () =>
      resolveGroupInviteWithSocket({
        socket: {
          groupGetInviteInfo: async () => {
            const err = new Error('gone');
            err.data = 410;
            throw err;
          }
        },
        connected: true,
        input: 'https://chat.whatsapp.com/ExpiredInviteCode123'
      }),
    (err) => err instanceof GroupInviteError && err.code === 'INVALID_GROUP_INVITE' && err.statusCode === 400
  );
});

test('POST /api/groups/resolve-invite exige autenticação, valida entrada e propaga sucesso e erros tipados', async () => {
  const app = createGatewayApp({
    gateway: {
      isConnected: () => true,
      getLatestQr: () => null,
      getQrUpdatedAt: () => null,
      getStatus: () => 'READY',
      sendSticker: async () => {},
      sendText: async () => {},
      resolveGroupInvite: async (input) => {
        if (input === 'not-ready') {
          throw new GroupInviteError('WHATSAPP_NOT_READY', 'Bot desconectado.', 409);
        }
        if (input === 'invalid') {
          throw new GroupInviteError('INVALID_GROUP_INVITE', 'Convite inválido.', 400);
        }
        return {
          groupJid: '120363044918273645@g.us',
          subject: 'Campanha do Dragão',
          inviteCode: 'AbCdEf1234567890',
          alreadyMember: false
        };
      }
    },
    whatsappApiKey: 'resolve-secret-key'
  });

  const server = app.listen(0);
  try {
    const { port } = server.address();
    const baseUrl = `http://127.0.0.1:${port}`;

    // Sem credencial -> 401
    const unauth = await fetch(`${baseUrl}/api/groups/resolve-invite`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ invite: 'https://chat.whatsapp.com/AbCdEf1234567890' })
    });
    assert.equal(unauth.status, 401);

    // Payload vazio -> 400
    const missing = await fetch(`${baseUrl}/api/groups/resolve-invite`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'X-Api-Key': 'resolve-secret-key'
      },
      body: JSON.stringify({})
    });
    assert.equal(missing.status, 400);
    assert.equal((await missing.json()).error, 'INVALID_GROUP_INVITE');

    // Sucesso -> 200
    const ok = await fetch(`${baseUrl}/api/groups/resolve-invite`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'X-Api-Key': 'resolve-secret-key'
      },
      body: JSON.stringify({ invite: 'https://chat.whatsapp.com/AbCdEf1234567890' })
    });
    assert.equal(ok.status, 200);
    assert.deepEqual(await ok.json(), {
      groupJid: '120363044918273645@g.us',
      subject: 'Campanha do Dragão',
      inviteCode: 'AbCdEf1234567890',
      alreadyMember: false
    });

    // Bot não conectado -> 409
    const notReady = await fetch(`${baseUrl}/api/groups/resolve-invite`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'x-gateway-token': 'resolve-secret-key'
      },
      body: JSON.stringify({ invite: 'not-ready' })
    });
    assert.equal(notReady.status, 409);
    assert.equal((await notReady.json()).error, 'WHATSAPP_NOT_READY');
  } finally {
    server.close();
  }
});
