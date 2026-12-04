package br.com.criticando.infrastructure.adapter.out.image;

import br.com.criticando.domain.exception.DomainException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebpStickerConverterAdapterTest {

    private final WebpStickerConverterAdapter converter = new WebpStickerConverterAdapter();

    @Test
    @DisplayName("Deve converter imagem PNG retangular em Sticker WebP 512x512 válido")
    void shouldConvertRectangularPngTo512x512Webp() throws Exception {
        BufferedImage original = new BufferedImage(800, 400, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2d = original.createGraphics();
        g2d.setColor(new Color(220, 50, 47));
        g2d.fillRect(0, 0, 800, 400);
        g2d.dispose();

        ByteArrayOutputStream pngOut = new ByteArrayOutputStream();
        ImageIO.write(original, "png", pngOut);

        byte[] webpBytes = converter.convertToWebpSticker(pngOut.toByteArray());

        assertThat(webpBytes).hasSizeGreaterThan(12);
        assertThat(new String(webpBytes, 0, 4, StandardCharsets.US_ASCII)).isEqualTo("RIFF");
        assertThat(new String(webpBytes, 8, 4, StandardCharsets.US_ASCII)).isEqualTo("WEBP");

        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(webpBytes));
        assertThat(decoded).isNotNull();
        assertThat(decoded.getWidth()).isEqualTo(512);
        assertThat(decoded.getHeight()).isEqualTo(512);
    }

    @Test
    @DisplayName("Deve rejeitar bytes inválidos ou vazios ao converter para WebP")
    void shouldRejectInvalidOrEmptyImageBytes() {
        assertThatThrownBy(() -> converter.convertToWebpSticker(new byte[0]))
                .isInstanceOf(DomainException.class);

        assertThatThrownBy(() -> converter.convertToWebpSticker("not-an-image".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(DomainException.class);
    }
}
