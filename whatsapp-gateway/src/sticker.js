import sharp from 'sharp';

export const STICKER_SIZE = 512;

export async function convertToWebpSticker512(inputBuffer) {
  if (!Buffer.isBuffer(inputBuffer) || inputBuffer.length === 0) {
    throw new Error('Buffer de imagem inválido ou vazio para conversão em Sticker WebP.');
  }

  return sharp(inputBuffer)
    .resize(STICKER_SIZE, STICKER_SIZE, {
      fit: 'contain',
      background: { r: 0, g: 0, b: 0, alpha: 0 }
    })
    .webp({ quality: 85 })
    .toBuffer();
}

export async function fetchAndConvertSticker(stickerUrl, fetchImpl = globalThis.fetch) {
  if (!stickerUrl || typeof stickerUrl !== 'string') {
    throw new Error('A URL da figurinha é obrigatória.');
  }

  const response = await fetchImpl(stickerUrl);
  if (!response.ok) {
    throw new Error(`Falha ao baixar imagem da figurinha (${response.status} ${response.statusText}).`);
  }

  const arrayBuffer = await response.arrayBuffer();
  return convertToWebpSticker512(Buffer.from(arrayBuffer));
}
