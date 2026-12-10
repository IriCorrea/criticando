package br.com.criticando.infrastructure.adapter.in.web;

import br.com.criticando.application.port.in.ManageCampaignUseCase;
import br.com.criticando.domain.model.Campaign;
import br.com.criticando.infrastructure.adapter.in.web.api.CampaignsApi;
import br.com.criticando.infrastructure.adapter.in.web.dto.CampaignResponse;
import br.com.criticando.infrastructure.adapter.in.web.dto.CreateCampaignRequest;
import br.com.criticando.infrastructure.adapter.in.web.dto.UpdateCampaignRequest;
import br.com.criticando.infrastructure.adapter.in.web.mapper.OpenApiWebMapper;
import br.com.criticando.infrastructure.security.AuthenticatedNarratorProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Objects;

@RestController
public class CampaignController implements CampaignsApi {

    private final ManageCampaignUseCase manageCampaignUseCase;
    private final AuthenticatedNarratorProvider narratorProvider;
    private final OpenApiWebMapper mapper;

    public CampaignController(
            ManageCampaignUseCase manageCampaignUseCase,
            AuthenticatedNarratorProvider narratorProvider,
            OpenApiWebMapper mapper
    ) {
        this.manageCampaignUseCase = Objects.requireNonNull(manageCampaignUseCase, "manageCampaignUseCase é obrigatório.");
        this.narratorProvider = Objects.requireNonNull(narratorProvider, "narratorProvider é obrigatório.");
        this.mapper = Objects.requireNonNull(mapper, "mapper é obrigatório.");
    }

    @Override
    public ResponseEntity<CampaignResponse> createCampaign(CreateCampaignRequest createCampaignRequest) {
        String narratorEmail = narratorProvider.getCurrentNarratorEmail();
        Campaign created = manageCampaignUseCase.createCampaign(
                mapper.toCreateCampaignCommand(createCampaignRequest, narratorEmail)
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(mapper.toCampaignResponse(created));
    }

    @Override
    public ResponseEntity<CampaignResponse> updateCampaign(
            String campaignId,
            UpdateCampaignRequest updateCampaignRequest
    ) {
        String narratorEmail = narratorProvider.getCurrentNarratorEmail();
        Campaign updated = manageCampaignUseCase.updateCampaign(
                mapper.toUpdateCampaignCommand(campaignId, updateCampaignRequest, narratorEmail)
        );
        return ResponseEntity.ok(mapper.toCampaignResponse(updated));
    }

    @Override
    public ResponseEntity<Void> deleteCampaign(String campaignId) {
        String narratorEmail = narratorProvider.getCurrentNarratorEmail();
        manageCampaignUseCase.deleteCampaign(campaignId, narratorEmail);
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<List<CampaignResponse>> listCampaigns() {
        String narratorEmail = narratorProvider.getCurrentNarratorEmail();
        List<Campaign> campaigns = manageCampaignUseCase.listByNarrator(narratorEmail);
        return ResponseEntity.ok(mapper.toCampaignResponseList(campaigns));
    }
}
