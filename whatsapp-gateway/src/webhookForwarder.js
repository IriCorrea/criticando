export function extractMessageText(messageContent) {
  if (!messageContent) {
    return '';
  }

  const unwrapped =
    messageContent.ephemeralMessage?.message ||
    messageContent.viewOnceMessage?.message ||
    messageContent;

  if (typeof unwrapped.conversation === 'string' && unwrapped.conversation.trim()) {
    return unwrapped.conversation.trim();
  }
  if (typeof unwrapped.extendedTextMessage?.text === 'string' && unwrapped.extendedTextMessage.text.trim()) {
    return unwrapped.extendedTextMessage.text.trim();
  }
  if (typeof unwrapped.imageMessage?.caption === 'string' && unwrapped.imageMessage.caption.trim()) {
    return unwrapped.imageMessage.caption.trim();
  }
  return '';
}

export async function forwardIncomingCommands(
  upsertEvent,
  { backendWebhookUrl, webhookApiKey, logger, fetchImpl = globalThis.fetch }
) {
  if (!upsertEvent || upsertEvent.type !== 'notify' || !Array.isArray(upsertEvent.messages)) {
    return [];
  }

  const forwarded = [];

  for (const msg of upsertEvent.messages) {
    const remoteJid = msg?.key?.remoteJid;
    const fromMe = Boolean(msg?.key?.fromMe);
    if (!remoteJid || remoteJid === 'status@broadcast' || fromMe) {
      continue;
    }

    const text = extractMessageText(msg.message);
    if (!text.startsWith('!')) {
      continue;
    }

    const payload = {
      event: 'messages.upsert',
      chatId: remoteJid,
      text,
      fromMe: false,
      data: {
        key: {
          remoteJid,
          fromMe: false,
          id: msg.key.id || ''
        },
        message: {
          conversation: text
        }
      }
    };

    try {
      const response = await fetchImpl(backendWebhookUrl, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'X-Webhook-Key': webhookApiKey,
          'X-Webhook-Api-Key': webhookApiKey
        },
        body: JSON.stringify(payload)
      });

      if (!response.ok) {
        logger?.warn?.(
          { status: response.status, chatId: remoteJid, command: text },
          'Backend retornou erro ao processar webhook de comando WhatsApp.'
        );
      } else {
        forwarded.push({ chatId: remoteJid, text });
      }
    } catch (err) {
      logger?.error?.({ err, chatId: remoteJid, command: text }, 'Falha de rede ao enviar comando ao backend.');
    }
  }

  return forwarded;
}
