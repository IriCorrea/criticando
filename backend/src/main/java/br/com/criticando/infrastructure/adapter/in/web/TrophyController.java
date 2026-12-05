package br.com.criticando.infrastructure.adapter.in.web;

import br.com.criticando.application.port.in.AwardTrophyUseCase;
import br.com.criticando.domain.model.Trophy;
import br.com.criticando.infrastructure.adapter.in.web.api.TrophiesApi;
import br.com.criticando.infrastructure.adapter.in.web.dto.AwardTrophyRequest;
import br.com.criticando.infrastructure.adapter.in.web.dto.TrophyResponse;
import br.com.criticando.infrastructure.adapter.in.web.mapper.OpenApiWebMapper;
import br.com.criticando.infrastructure.security.AuthenticatedNarratorProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;

@RestController
public class TrophyController implements TrophiesApi {

    private final AwardTrophyUseCase awardTrophyUseCase;
    private final AuthenticatedNarratorProvider narratorProvider;
    private final OpenApiWebMapper mapper;

    public TrophyController(
            AwardTrophyUseCase awardTrophyUseCase,
            AuthenticatedNarratorProvider narratorProvider,
            OpenApiWebMapper mapper
    ) {
        this.awardTrophyUseCase = Objects.requireNonNull(awardTrophyUseCase, "awardTrophyUseCase é obrigatório.");
        this.narratorProvider = Objects.requireNonNull(narratorProvider, "narratorProvider é obrigatório.");
        this.mapper = Objects.requireNonNull(mapper, "mapper é obrigatório.");
    }

    @Override
    public ResponseEntity<TrophyResponse> awardTrophy(String campaignId, AwardTrophyRequest awardTrophyRequest) {
        String narratorEmail = narratorProvider.getCurrentNarratorEmail();
        Trophy awarded = awardTrophyUseCase.awardTrophy(
                mapper.toAwardTrophyCommand(campaignId, narratorEmail, awardTrophyRequest)
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(mapper.toTrophyResponse(awarded));
    }
}
