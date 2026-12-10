package br.com.criticando.infrastructure.adapter.in.web;

import br.com.criticando.application.port.in.ManageAchievementUseCase;
import br.com.criticando.domain.exception.DomainException;
import br.com.criticando.domain.model.Achievement;
import br.com.criticando.infrastructure.adapter.in.web.api.AchievementsApi;
import br.com.criticando.infrastructure.adapter.in.web.dto.AchievementResponse;
import br.com.criticando.infrastructure.adapter.in.web.mapper.OpenApiWebMapper;
import br.com.criticando.infrastructure.security.AuthenticatedNarratorProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Objects;

@RestController
public class AchievementController implements AchievementsApi {

    private final ManageAchievementUseCase manageAchievementUseCase;
    private final AuthenticatedNarratorProvider narratorProvider;
    private final OpenApiWebMapper mapper;

    public AchievementController(
            ManageAchievementUseCase manageAchievementUseCase,
            AuthenticatedNarratorProvider narratorProvider,
            OpenApiWebMapper mapper
    ) {
        this.manageAchievementUseCase = Objects.requireNonNull(manageAchievementUseCase, "manageAchievementUseCase é obrigatório.");
        this.narratorProvider = Objects.requireNonNull(narratorProvider, "narratorProvider é obrigatório.");
        this.mapper = Objects.requireNonNull(mapper, "mapper é obrigatório.");
    }

    @Override
    public ResponseEntity<AchievementResponse> createCampaignAchievement(
            String campaignId,
            String title,
            String description,
            MultipartFile image
    ) {
        String narratorEmail = narratorProvider.getCurrentNarratorEmail();
        byte[] imageBytes = extractBytes(image);
        Achievement created = manageAchievementUseCase.createCustomAchievement(
                mapper.toCreateAchievementCommand(
                        campaignId,
                        narratorEmail,
                        title,
                        description,
                        imageBytes,
                        image != null ? image.getContentType() : null,
                        image != null ? image.getOriginalFilename() : null
                )
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(mapper.toAchievementResponse(created));
    }

    @Override
    public ResponseEntity<List<AchievementResponse>> listCampaignAchievements(String campaignId) {
        String narratorEmail = narratorProvider.getCurrentNarratorEmail();
        List<Achievement> achievements = manageAchievementUseCase.listAvailableForCampaign(campaignId, narratorEmail);
        return ResponseEntity.ok(mapper.toAchievementResponseList(achievements));
    }

    @Override
    public ResponseEntity<AchievementResponse> updateCampaignAchievement(
            String campaignId,
            String achievementId,
            String title,
            String description,
            MultipartFile image
    ) {
        String narratorEmail = narratorProvider.getCurrentNarratorEmail();
        byte[] imageBytes = extractOptionalBytes(image);
        Achievement updated = manageAchievementUseCase.updateAchievement(
                mapper.toUpdateAchievementCommand(
                        campaignId,
                        achievementId,
                        narratorEmail,
                        title,
                        description,
                        imageBytes,
                        imageBytes != null && image != null ? image.getContentType() : null,
                        imageBytes != null && image != null ? image.getOriginalFilename() : null
                )
        );
        return ResponseEntity.ok(mapper.toAchievementResponse(updated));
    }

    private static byte[] extractBytes(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new DomainException("O arquivo de imagem da conquista é obrigatório.");
        }
        try {
            return file.getBytes();
        } catch (IOException ex) {
            throw new DomainException("Não foi possível ler o arquivo de imagem enviado.", ex);
        }
    }

    private static byte[] extractOptionalBytes(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            return null;
        }
        try {
            return file.getBytes();
        } catch (IOException ex) {
            throw new DomainException("Não foi possível ler o arquivo de imagem enviado.", ex);
        }
    }
}
