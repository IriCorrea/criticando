package br.com.criticando.infrastructure.adapter.in.web;

import br.com.criticando.application.port.in.QueryPublicMuralUseCase;
import br.com.criticando.application.port.in.QueryPublicMuralUseCase.PublicMuralView;
import br.com.criticando.infrastructure.adapter.in.web.api.PublicMuralApi;
import br.com.criticando.infrastructure.adapter.in.web.dto.PublicMuralResponse;
import br.com.criticando.infrastructure.adapter.in.web.mapper.OpenApiWebMapper;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;
import java.util.Optional;

@RestController
public class PublicMuralController implements PublicMuralApi {

    private final QueryPublicMuralUseCase queryPublicMuralUseCase;
    private final OpenApiWebMapper mapper;

    public PublicMuralController(
            QueryPublicMuralUseCase queryPublicMuralUseCase,
            OpenApiWebMapper mapper
    ) {
        this.queryPublicMuralUseCase = Objects.requireNonNull(queryPublicMuralUseCase, "queryPublicMuralUseCase é obrigatório.");
        this.mapper = Objects.requireNonNull(mapper, "mapper é obrigatório.");
    }

    @Override
    public ResponseEntity<PublicMuralResponse> getPublicMural(String publicSlug, String player) {
        PublicMuralView view = queryPublicMuralUseCase.getByPublicSlug(publicSlug, Optional.ofNullable(player));
        return ResponseEntity.ok(mapper.toPublicMuralResponse(view));
    }
}
