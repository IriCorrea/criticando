export function normalizeWhatsappJid(rawTarget) {
  if (!rawTarget || typeof rawTarget !== 'string' || !rawTarget.trim()) {
    throw new Error('Destino do WhatsApp (to) é obrigatório.');
  }

  const trimmed = rawTarget.trim();
  if (trimmed.includes('@')) {
    return trimmed;
  }

  const digitsOnly = trimmed.replace(/\D+/g, '');
  if (!digitsOnly) {
    throw new Error(`Destino do WhatsApp inválido: '${trimmed}'.`);
  }

  return `${digitsOnly}@s.whatsapp.net`;
}
