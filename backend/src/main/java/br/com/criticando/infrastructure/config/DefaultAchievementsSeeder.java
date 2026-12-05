package br.com.criticando.infrastructure.config;

import br.com.criticando.application.port.out.AchievementRepositoryPort;
import br.com.criticando.application.port.out.MediaStoragePort;
import br.com.criticando.application.port.out.StickerConverterPort;
import br.com.criticando.domain.model.Achievement;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@ConditionalOnProperty(
        prefix = "criticando.seeder",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class DefaultAchievementsSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DefaultAchievementsSeeder.class);

    private record SeedDefinition(
            String id,
            String title,
            String description,
            String badgeLabel,
            Color primaryColor,
            Color accentColor
    ) {
    }

    private static final List<SeedDefinition> DEFAULT_SEEDS = List.of(
            new SeedDefinition(
                    "global-acerto-critico",
                    "Acerto Crítico!",
                    "Tirou 20 natural no momento decisivo da cena.",
                    "D20 = 20",
                    new Color(180, 120, 20),
                    new Color(255, 215, 64)
            ),
            new SeedDefinition(
                    "global-falha-critica",
                    "Falha Crítica!",
                    "Tirou 1 natural e transformou o plano em um caos memorável.",
                    "D20 = 1",
                    new Color(145, 28, 38),
                    new Color(244, 88, 102)
            ),
            new SeedDefinition(
                    "global-primeiro-sangue",
                    "Primeiro Sangue",
                    "Desferiu o golpe inaugural do combate contra a ameaça principal.",
                    "1ST HIT",
                    new Color(110, 32, 92),
                    new Color(218, 112, 214)
            ),
            new SeedDefinition(
                    "global-mestre-da-labia",
                    "Mestre da Lábia",
                    "Resolveu um encontro mortal apenas na interpretação e persuasão.",
                    "CHA +20",
                    new Color(22, 98, 126),
                    new Color(94, 214, 248)
            ),
            new SeedDefinition(
                    "global-sobrevivente-improvavel",
                    "Sobrevivente Improvável",
                    "Permaneceu de pé com 1 PV contra todas as probabilidades.",
                    "1 HP",
                    new Color(28, 112, 68),
                    new Color(98, 232, 156)
            )
    );

    private final AchievementRepositoryPort achievementRepositoryPort;
    private final StickerConverterPort stickerConverterPort;
    private final MediaStoragePort mediaStoragePort;

    public DefaultAchievementsSeeder(
            AchievementRepositoryPort achievementRepositoryPort,
            StickerConverterPort stickerConverterPort,
            MediaStoragePort mediaStoragePort
    ) {
        this.achievementRepositoryPort = Objects.requireNonNull(achievementRepositoryPort, "achievementRepositoryPort é obrigatório.");
        this.stickerConverterPort = Objects.requireNonNull(stickerConverterPort, "stickerConverterPort é obrigatório.");
        this.mediaStoragePort = Objects.requireNonNull(mediaStoragePort, "mediaStoragePort é obrigatório.");
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            Set<String> existingIds = achievementRepositoryPort.findByScope(Achievement.GLOBAL_SCOPE)
                    .stream()
                    .map(Achievement::id)
                    .collect(Collectors.toSet());

            int seededCount = 0;
            for (SeedDefinition seed : DEFAULT_SEEDS) {
                if (existingIds.contains(seed.id())) {
                    continue;
                }

                byte[] pngBytes = renderBadgePng(seed);
                byte[] webpBytes = stickerConverterPort.convertToWebpSticker(pngBytes);

                String originalUrl = mediaStoragePort.uploadMedia(
                        "orig-" + seed.id() + ".png",
                        pngBytes,
                        "image/png"
                );
                String stickerUrl = mediaStoragePort.uploadMedia(
                        "sticker-" + seed.id() + ".webp",
                        webpBytes,
                        "image/webp"
                );

                Achievement globalAchievement = Achievement.restore(
                        seed.id(),
                        Achievement.GLOBAL_SCOPE,
                        seed.title(),
                        seed.description(),
                        originalUrl,
                        stickerUrl,
                        Achievement.SYSTEM_CREATOR
                );
                achievementRepositoryPort.save(globalAchievement);
                seededCount++;
            }

            if (seededCount > 0) {
                log.info("DefaultAchievementsSeeder criou {} conquistas padrão GLOBAL.", seededCount);
            }
        } catch (Exception ex) {
            log.warn("Não foi possível concluir o seed inicial de conquistas GLOBAL: {}", ex.getMessage());
        }
    }

    private static byte[] renderBadgePng(SeedDefinition seed) throws IOException {
        int size = 512;
        BufferedImage badge = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2d = badge.createGraphics();
        try {
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2d.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            RoundRectangle2D shield = new RoundRectangle2D.Double(32, 32, size - 64, size - 64, 96, 96);
            g2d.setPaint(new GradientPaint(0, 32, seed.primaryColor(), 0, size - 32, Color.DARK_GRAY));
            g2d.fill(shield);

            g2d.setColor(seed.accentColor());
            g2d.setStroke(new BasicStroke(14f));
            g2d.draw(shield);

            g2d.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 64));
            drawCenteredText(g2d, seed.badgeLabel(), size / 2, 235);

            g2d.setColor(Color.WHITE);
            g2d.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 34));
            drawCenteredText(g2d, seed.title(), size / 2, 330);
        } finally {
            g2d.dispose();
        }

        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            ImageIO.write(badge, "png", baos);
            return baos.toByteArray();
        }
    }

    private static void drawCenteredText(Graphics2D g2d, String text, int centerX, int baselineY) {
        FontMetrics metrics = g2d.getFontMetrics();
        int x = centerX - (metrics.stringWidth(text) / 2);
        g2d.drawString(text, x, baselineY);
    }
}
