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
import org.springframework.core.io.ClassPathResource;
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
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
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

    private static final Set<String> LEGACY_OBSOLETE_IDS = Set.of(
            "global-acerto-critico",
            "global-falha-critica",
            "global-primeiro-sangue",
            "global-mestre-da-labia",
            "global-sobrevivente-improvavel"
    );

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
                    "global-falha-critica-4k",
                    "Falha Crítica em 4K",
                    "Errou tão bonito que até os dados sentiram vergonha.",
                    "D20 = 1",
                    new Color(158, 57, 34),
                    new Color(253, 249, 241)
            ),
            new SeedDefinition(
                    "global-sobrevivente-1hp",
                    "Sobrevivente de 1 HP",
                    "Estava a um golpe da morte, mas a morte perdeu a iniciativa..",
                    "1 HP",
                    new Color(142, 46, 34),
                    new Color(250, 232, 198)
            ),
            new SeedDefinition(
                    "global-plano-duvidoso",
                    "Plano Duvidoso, Execução Perfeita",
                    "Não fazia sentido. Funcionou. Não faça perguntas.",
                    "PLANO!",
                    new Color(128, 72, 32),
                    new Color(246, 212, 134)
            ),
            new SeedDefinition(
                    "global-ima-de-encrenca",
                    "Imã de Encrenca",
                    "Se tem perigo, você já está a caminho.",
                    "PERIGO",
                    new Color(156, 52, 36),
                    new Color(249, 224, 186)
            ),
            new SeedDefinition(
                    "global-diplomacia-improvavel",
                    "Diplomacia Improvável",
                    "Falou tanto que até o inimigo esqueceu de atacar.",
                    "CHA +20",
                    new Color(118, 62, 42),
                    new Color(253, 243, 218)
            ),
            new SeedDefinition(
                    "global-especialista-distracoes",
                    "Especialista em Distrações",
                    "Virou o problema para resolver o problema.",
                    "TRUQUE",
                    new Color(138, 64, 34),
                    new Color(252, 236, 196)
            ),
            new SeedDefinition(
                    "global-virada-de-chave",
                    "Virada de Chave",
                    "Era um desastre. Agora é uma história de sucesso.",
                    "VIRADA",
                    new Color(162, 82, 28),
                    new Color(255, 232, 168)
            ),
            new SeedDefinition(
                    "global-matador-de-gigantes",
                    "Matador de Gigantes",
                    "Pequeno no nível, gigante no estrago.",
                    "GIGANTE",
                    new Color(130, 42, 30),
                    new Color(250, 228, 192)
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
            List<Achievement> existingGlobals = achievementRepositoryPort.findByScope(Achievement.GLOBAL_SCOPE);

            int removedLegacyCount = 0;
            for (Achievement existing : existingGlobals) {
                if (LEGACY_OBSOLETE_IDS.contains(existing.id())) {
                    achievementRepositoryPort.delete(existing);
                    removedLegacyCount++;
                }
            }

            Map<String, Achievement> existingById = existingGlobals.stream()
                    .filter(existing -> !LEGACY_OBSOLETE_IDS.contains(existing.id()))
                    .collect(Collectors.toMap(Achievement::id, Function.identity(), (first, second) -> first));

            int createdCount = 0;
            int updatedCount = 0;
            for (SeedDefinition seed : DEFAULT_SEEDS) {
                boolean alreadyExists = existingById.containsKey(seed.id());

                byte[] pngBytes = loadSeedArtworkPng(seed);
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

                if (alreadyExists) {
                    updatedCount++;
                } else {
                    createdCount++;
                }
            }

            if (removedLegacyCount > 0 || createdCount > 0 || updatedCount > 0) {
                log.info(
                        "DefaultAchievementsSeeder sincronizou catálogo GLOBAL: {} criadas, {} atualizadas, {} legadas removidas.",
                        createdCount,
                        updatedCount,
                        removedLegacyCount
                );
            }
        } catch (Exception ex) {
            log.warn("Não foi possível concluir o seed inicial de conquistas GLOBAL: {}", ex.getMessage());
        }
    }

    private static byte[] loadSeedArtworkPng(SeedDefinition seed) throws IOException {
        ClassPathResource resource = new ClassPathResource("default-achievements/" + seed.id() + ".png");
        if (resource.exists()) {
            try (InputStream stream = resource.getInputStream()) {
                return stream.readAllBytes();
            }
        }
        return renderBadgePng(seed);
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
            g2d.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 30));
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
