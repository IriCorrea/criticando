export function loadConfig(env = process.env) {
  const port = Number.parseInt(env.PORT || '3001', 10);
  const sessionDir = (env.SESSION_DIR || '/app/session').trim();
  const whatsappApiKey = (env.WHATSAPP_API_KEY || '').trim();
  const gatewayToken = (env.WHATSAPP_GATEWAY_TOKEN || '').trim() || whatsappApiKey;
  const backendWebhookUrl = (env.BACKEND_WEBHOOK_URL || '').trim();
  const webhookApiKey = (env.WEBHOOK_API_KEY || '').trim();
  const logLevel = (env.LOG_LEVEL || 'info').trim();

  const storageBlobEndpoint = (env.STORAGE_BLOB_ENDPOINT || '').trim();
  const storageConnectionString = (
    env.STORAGE_CONNECTION_STRING ||
    env.AZURE_STORAGE_CONNECTION_STRING ||
    ''
  ).trim();
  const sessionBlobContainerName = (
    env.WHATSAPP_SESSION_BLOB_CONTAINER_NAME || 'whatsapp-session'
  ).trim();
  const azureClientId = (env.AZURE_CLIENT_ID || '').trim();
  const parsedDebounce = Number.parseInt(env.SESSION_SYNC_DEBOUNCE_MS || '1000', 10);
  const sessionSyncDebounceMs =
    Number.isFinite(parsedDebounce) && parsedDebounce >= 0 ? parsedDebounce : 1000;

  if (!whatsappApiKey) {
    throw new Error('Variável de ambiente obrigatória ausente: WHATSAPP_API_KEY');
  }
  if (!backendWebhookUrl) {
    throw new Error('Variável de ambiente obrigatória ausente: BACKEND_WEBHOOK_URL');
  }
  if (!webhookApiKey) {
    throw new Error('Variável de ambiente obrigatória ausente: WEBHOOK_API_KEY');
  }

  return Object.freeze({
    port,
    sessionDir,
    whatsappApiKey,
    gatewayToken,
    backendWebhookUrl,
    webhookApiKey,
    logLevel,
    storageBlobEndpoint,
    storageConnectionString,
    sessionBlobContainerName,
    azureClientId,
    sessionSyncDebounceMs
  });
}
