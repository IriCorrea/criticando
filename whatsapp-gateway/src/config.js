export function loadConfig(env = process.env) {
  const port = Number.parseInt(env.PORT || '3001', 10);
  const sessionDir = (env.SESSION_DIR || '/app/session').trim();
  const whatsappApiKey = (env.WHATSAPP_API_KEY || '').trim();
  const backendWebhookUrl = (env.BACKEND_WEBHOOK_URL || '').trim();
  const webhookApiKey = (env.WEBHOOK_API_KEY || '').trim();
  const logLevel = (env.LOG_LEVEL || 'info').trim();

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
    backendWebhookUrl,
    webhookApiKey,
    logLevel
  });
}
