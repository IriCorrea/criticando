package br.com.criticando.application.service;

import br.com.criticando.application.port.in.ManageAchievementUseCase.CreateAchievementCommand;
import br.com.criticando.application.port.out.AchievementRepositoryPort;
import br.com.criticando.application.port.out.CampaignRepositoryPort;
import br.com.criticando.application.port.out.MediaStoragePort;
import br.com.criticando.application.port.out.StickerConverterPort;
import br.com.criticando.domain.exception.DomainException;
import br.com.criticando.domain.exception.UnauthorizedCampaignAccessException;
import br.com.criticando.domain.model.Achievement;
import br.com.criticando.domain.model.Campaign;
import br.com.criticando.domain.model.CampaignSlug;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AchievementApplicationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-04T20:00:00Z");

    @Mock
    private CampaignRepositoryPort campaignRepositoryPort;

    @Mock
    private AchievementRepositoryPort achievementRepositoryPort;

    @Mock
    private StickerConverterPort stickerConverterPort;

    @Mock
    private MediaStoragePort mediaStoragePort;

    private AchievementApplicationService service;

    private Campaign campaign;

    @BeforeEach
    void setUp() {
        service = new AchievementApplicationService(
                campaignRepositoryPort,
                achievementRepositoryPort,
                stickerConverterPort,
                mediaStoragePort
        );
        campaign = Campaign.restore(
                "camp-1",
                "narrador@gmail.com",
                "Crônicas de Arton",
                CampaignSlug.of("cronicas-de-arton-1a2b"),
                "1203630001@g.us",
                NOW
        );
    }

    @Test
    @DisplayName("Deve listar conquistas GLOBAL seguidas das conquistas customizadas da campanha")
    void shouldListGlobalAndCampaignAchievements() {
        Achievement global = Achievement.createGlobal(
                "Acerto Crítico!",
                "20 natural.",
                "https://blob.example/orig-g.png",
                "https://blob.example/sticker-g.webp"
        );
        Achievement custom = Achievement.createForCampaign(
                "camp-1",
                "Matador do Dragão",
                "Derrotou Sckhar.",
                "https://blob.example/orig-c.png",
                "https://blob.example/sticker-c.webp",
                "narrador@gmail.com"
        );

        when(campaignRepositoryPort.findById("camp-1")).thenReturn(Optional.of(campaign));
        when(achievementRepositoryPort.findByScope("GLOBAL")).thenReturn(List.of(global));
        when(achievementRepositoryPort.findByScope("campaign:camp-1")).thenReturn(List.of(custom));

        List<Achievement> result = service.listAvailableForCampaign("camp-1", "narrador@gmail.com");

        assertThat(result).containsExactly(global, custom);
    }

    @Test
    @DisplayName("Deve converter imagem em WebP 512x512, fazer upload de ambas no Storage e salvar conquista customizada")
    void shouldCreateCustomAchievementConvertingToWebpAndUploadingBothImages() {
        byte[] pngBytes = "fake-png-bytes".getBytes(StandardCharsets.UTF_8);
        byte[] webpBytes = "fake-webp-512x512".getBytes(StandardCharsets.UTF_8);

        when(campaignRepositoryPort.findById("camp-1")).thenReturn(Optional.of(campaign));
        when(stickerConverterPort.convertToWebpSticker(pngBytes)).thenReturn(webpBytes);
        when(mediaStoragePort.uploadMedia(argThat(name -> name != null && name.startsWith("orig-") && name.endsWith(".png")), eq(pngBytes), eq("image/png")))
                .thenReturn("https://blob.example/achievements/orig-custom.png");
        when(mediaStoragePort.uploadMedia(argThat(name -> name != null && name.startsWith("sticker-") && name.endsWith(".webp")), eq(webpBytes), eq("image/webp")))
                .thenReturn("https://blob.example/achievements/sticker-custom.webp");
        when(achievementRepositoryPort.save(any(Achievement.class))).thenAnswer(inv -> inv.getArgument(0));

        Achievement saved = service.createCustomAchievement(new CreateAchievementCommand(
                "camp-1",
                "narrador@gmail.com",
                "Mímico faminto",
                "Abriu o baú errado na masmorra.",
                pngBytes,
                "image/png",
                "mimico.png"
        ));

        assertThat(saved.scope()).isEqualTo("campaign:camp-1");
        assertThat(saved.title()).isEqualTo("Mímico faminto");
        assertThat(saved.originalImageUrl()).isEqualTo("https://blob.example/achievements/orig-custom.png");
        assertThat(saved.stickerWebpUrl()).isEqualTo("https://blob.example/achievements/sticker-custom.webp");
        assertThat(saved.createdBy()).isEqualTo("narrador@gmail.com");

        verify(stickerConverterPort).convertToWebpSticker(pngBytes);
        verify(achievementRepositoryPort).save(saved);
    }

    @Test
    @DisplayName("Deve rejeitar criação de conquista por narrador não autorizado ou MIME type inválido")
    void shouldRejectUnauthorizedNarratorOrUnsupportedMimeType() {
        when(campaignRepositoryPort.findById("camp-1")).thenReturn(Optional.of(campaign));

        assertThatThrownBy(() -> service.createCustomAchievement(new CreateAchievementCommand(
                "camp-1",
                "outro@gmail.com",
                "Conquista",
                "Desc",
                new byte[]{1, 2, 3},
                "image/png",
                "img.png"
        ))).isInstanceOf(UnauthorizedCampaignAccessException.class);

        assertThatThrownBy(() -> service.createCustomAchievement(new CreateAchievementCommand(
                "camp-1",
                "narrador@gmail.com",
                "Conquista",
                "Desc",
                new byte[]{1, 2, 3},
                "application/pdf",
                "doc.pdf"
        ))).isInstanceOf(DomainException.class)
                .hasMessageContaining("Formato de imagem não suportado");

        verifyNoInteractions(stickerConverterPort, mediaStoragePort);
    }

    @Test
    @DisplayName("Deve editar conquista customizada sem exigir nova imagem preservando URLs atuais")
    void shouldUpdateCustomAchievementWithoutReplacingImage() {
        Achievement custom = Achievement.createForCampaign(
                "ach-custom-1",
                "camp-1",
                "Título Antigo",
                "Descrição antiga.",
                "https://blob.example/orig-old.png",
                "https://blob.example/sticker-old.webp",
                "narrador@gmail.com"
        );

        when(campaignRepositoryPort.findById("camp-1")).thenReturn(Optional.of(campaign));
        when(achievementRepositoryPort.findById("ach-custom-1")).thenReturn(Optional.of(custom));
        when(achievementRepositoryPort.save(any(Achievement.class))).thenAnswer(inv -> inv.getArgument(0));

        Achievement updated = service.updateAchievement(
                new br.com.criticando.application.port.in.ManageAchievementUseCase.UpdateAchievementCommand(
                        "camp-1",
                        "ach-custom-1",
                        "narrador@gmail.com",
                        "Título Novo",
                        "Descrição atualizada.",
                        null,
                        null,
                        null
                )
        );

        assertThat(updated.id()).isEqualTo("ach-custom-1");
        assertThat(updated.scope()).isEqualTo("campaign:camp-1");
        assertThat(updated.title()).isEqualTo("Título Novo");
        assertThat(updated.description()).isEqualTo("Descrição atualizada.");
        assertThat(updated.originalImageUrl()).isEqualTo("https://blob.example/orig-old.png");
        assertThat(updated.stickerWebpUrl()).isEqualTo("https://blob.example/sticker-old.webp");
        verifyNoInteractions(stickerConverterPort, mediaStoragePort);
    }

    @Test
    @DisplayName("Deve personalizar conquista GLOBAL criando override no escopo da campanha e ocultando a original na listagem")
    void shouldCustomizeGlobalAchievementAsCampaignOverrideAndHideOriginalInCatalog() {
        Achievement global = Achievement.restore(
                "global-falha-critica-4k",
                Achievement.GLOBAL_SCOPE,
                "Falha Crítica em 4K",
                "Errou tão bonito que até os dados sentiram vergonha.",
                "https://blob.example/orig-4k.png",
                "https://blob.example/sticker-4k.webp",
                Achievement.SYSTEM_CREATOR
        );

        byte[] newPng = "new-png".getBytes(StandardCharsets.UTF_8);
        byte[] newWebp = "new-webp".getBytes(StandardCharsets.UTF_8);

        when(campaignRepositoryPort.findById("camp-1")).thenReturn(Optional.of(campaign));
        when(achievementRepositoryPort.findById("global-falha-critica-4k")).thenReturn(Optional.of(global));
        when(stickerConverterPort.convertToWebpSticker(newPng)).thenReturn(newWebp);
        when(mediaStoragePort.uploadMedia(argThat(n -> n != null && n.startsWith("orig-")), eq(newPng), eq("image/png")))
                .thenReturn("https://blob.example/orig-new.png");
        when(mediaStoragePort.uploadMedia(argThat(n -> n != null && n.startsWith("sticker-")), eq(newWebp), eq("image/webp")))
                .thenReturn("https://blob.example/sticker-new.webp");
        when(achievementRepositoryPort.save(any(Achievement.class))).thenAnswer(inv -> inv.getArgument(0));

        Achievement override = service.updateAchievement(
                new br.com.criticando.application.port.in.ManageAchievementUseCase.UpdateAchievementCommand(
                        "camp-1",
                        "global-falha-critica-4k",
                        "narrador@gmail.com",
                        "Falha Crítica da Taverna",
                        "Quebrou o balcão com 1 natural.",
                        newPng,
                        "image/png",
                        "taverna.png"
                )
        );

        assertThat(override.id()).isEqualTo("global-falha-critica-4k__override__camp-1");
        assertThat(override.scope()).isEqualTo("campaign:camp-1");
        assertThat(override.originalImageUrl()).isEqualTo("https://blob.example/orig-new.png");
        assertThat(override.stickerWebpUrl()).isEqualTo("https://blob.example/sticker-new.webp");

        when(achievementRepositoryPort.findByScope(Achievement.GLOBAL_SCOPE)).thenReturn(List.of(global));
        when(achievementRepositoryPort.findByScope("campaign:camp-1")).thenReturn(List.of(override));

        List<Achievement> catalog = service.listAvailableForCampaign("camp-1", "narrador@gmail.com");
        assertThat(catalog).containsExactly(override);
    }
}
