package br.com.criticando.infrastructure.adapter.out.image;

import br.com.criticando.application.port.out.StickerConverterPort;
import br.com.criticando.domain.exception.DomainException;
import org.springframework.stereotype.Component;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

@Component
public class WebpStickerConverterAdapter implements StickerConverterPort {

    public static final int STICKER_DIMENSION = 512;

    @Override
    public byte[] convertToWebpSticker(byte[] originalImageBytes) {
        if (originalImageBytes == null || originalImageBytes.length == 0) {
            throw new DomainException("Os bytes da imagem original são obrigatórios para conversão em Sticker WebP.");
        }

        BufferedImage sourceImage = readImage(originalImageBytes);
        BufferedImage stickerCanvas = resizeContainedOnTransparentSquare(sourceImage, STICKER_DIMENSION);
        return encodeWebp(stickerCanvas);
    }

    private static BufferedImage readImage(byte[] imageBytes) {
        try (ByteArrayInputStream input = new ByteArrayInputStream(imageBytes)) {
            BufferedImage image = ImageIO.read(input);
            if (image == null || image.getWidth() <= 0 || image.getHeight() <= 0) {
                throw new DomainException("Arquivo de imagem inválido ou formato não reconhecido.");
            }
            return image;
        } catch (IOException ex) {
            throw new DomainException("Falha ao decodificar os bytes da imagem enviada.", ex);
        }
    }

    private static BufferedImage resizeContainedOnTransparentSquare(BufferedImage source, int targetSize) {
        int srcWidth = source.getWidth();
        int srcHeight = source.getHeight();

        double scale = Math.min((double) targetSize / srcWidth, (double) targetSize / srcHeight);
        int drawWidth = Math.max(1, (int) Math.round(srcWidth * scale));
        int drawHeight = Math.max(1, (int) Math.round(srcHeight * scale));
        int offsetX = (targetSize - drawWidth) / 2;
        int offsetY = (targetSize - drawHeight) / 2;

        BufferedImage canvas = new BufferedImage(targetSize, targetSize, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2d = canvas.createGraphics();
        try {
            g2d.setComposite(AlphaComposite.Clear);
            g2d.fillRect(0, 0, targetSize, targetSize);

            g2d.setComposite(AlphaComposite.SrcOver);
            g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g2d.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2d.drawImage(source, offsetX, offsetY, drawWidth, drawHeight, null);
        } finally {
            g2d.dispose();
        }
        return canvas;
    }

    private static byte[] encodeWebp(BufferedImage image) {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByMIMEType("image/webp");
        if (!writers.hasNext()) {
            writers = ImageIO.getImageWritersByFormatName("webp");
        }
        if (!writers.hasNext()) {
            throw new DomainException("Nenhum encoder ImageIO para formato WebP disponível no runtime.");
        }

        ImageWriter writer = writers.next();
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             ImageOutputStream ios = ImageIO.createImageOutputStream(baos)) {
            writer.setOutput(ios);
            ImageWriteParam writeParam = writer.getDefaultWriteParam();
            if (writeParam.canWriteCompressed()) {
                writeParam.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                String[] compressionTypes = writeParam.getCompressionTypes();
                if (compressionTypes != null && compressionTypes.length > 0) {
                    writeParam.setCompressionType(compressionTypes[0]);
                }
                writeParam.setCompressionQuality(0.85f);
            }
            writer.write(null, new IIOImage(image, null, null), writeParam);
            ios.flush();
            byte[] encoded = baos.toByteArray();
            if (encoded.length == 0) {
                throw new DomainException("A codificação WebP produziu saída vazia.");
            }
            return encoded;
        } catch (IOException ex) {
            throw new DomainException("Erro ao codificar imagem em Sticker WebP 512x512.", ex);
        } finally {
            writer.dispose();
        }
    }
}
