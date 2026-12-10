package br.com.criticando.infrastructure.adapter.in.web;

import br.com.criticando.application.port.in.ResolveWhatsappGroupInviteUseCase;
import br.com.criticando.application.port.in.WhatsappLifecycleUseCase;
import br.com.criticando.application.port.in.WhatsappLifecycleUseCase.WhatsappGatewaySnapshot;
import br.com.criticando.domain.model.GatewayQrState;
import br.com.criticando.domain.model.WhatsappGroupInviteResolution;
import br.com.criticando.infrastructure.adapter.in.web.api.WhatsappLifecycleApi;
import br.com.criticando.infrastructure.adapter.in.web.dto.ResolveWhatsappGroupInviteRequest;
import br.com.criticando.infrastructure.adapter.in.web.dto.ResolveWhatsappGroupInviteResponse;
import br.com.criticando.infrastructure.adapter.in.web.dto.WhatsappQrResponse;
import br.com.criticando.infrastructure.adapter.in.web.dto.WhatsappStatusResponse;
import br.com.criticando.infrastructure.adapter.in.web.mapper.OpenApiWebMapper;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;

@RestController
public class WhatsappLifecycleController implements WhatsappLifecycleApi {

    private final WhatsappLifecycleUseCase whatsappLifecycleUseCase;
    private final ResolveWhatsappGroupInviteUseCase resolveWhatsappGroupInviteUseCase;
    private final OpenApiWebMapper mapper;

    public WhatsappLifecycleController(
            WhatsappLifecycleUseCase whatsappLifecycleUseCase,
            ResolveWhatsappGroupInviteUseCase resolveWhatsappGroupInviteUseCase,
            OpenApiWebMapper mapper
    ) {
        this.whatsappLifecycleUseCase = Objects.requireNonNull(whatsappLifecycleUseCase, "whatsappLifecycleUseCase é obrigatório.");
        this.resolveWhatsappGroupInviteUseCase = Objects.requireNonNull(resolveWhatsappGroupInviteUseCase, "resolveWhatsappGroupInviteUseCase é obrigatório.");
        this.mapper = Objects.requireNonNull(mapper, "mapper é obrigatório.");
    }

    @Override
    public ResponseEntity<WhatsappStatusResponse> getWhatsappGatewayStatus() {
        WhatsappGatewaySnapshot snapshot = whatsappLifecycleUseCase.getStatus();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(mapper.toWhatsappStatusResponse(snapshot));
    }

    @Override
    public ResponseEntity<WhatsappStatusResponse> wakeWhatsappGateway() {
        WhatsappGatewaySnapshot snapshot = whatsappLifecycleUseCase.wakeUp();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(mapper.toWhatsappStatusResponse(snapshot));
    }

    @Override
    public ResponseEntity<WhatsappQrResponse> getWhatsappPairingQr() {
        GatewayQrState qrState = whatsappLifecycleUseCase.getPairingQr();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(mapper.toWhatsappQrResponse(qrState));
    }

    @Override
    public ResponseEntity<ResolveWhatsappGroupInviteResponse> resolveWhatsappGroupInvite(
            ResolveWhatsappGroupInviteRequest resolveWhatsappGroupInviteRequest
    ) {
        WhatsappGroupInviteResolution resolution = resolveWhatsappGroupInviteUseCase.resolveGroupInvite(
                resolveWhatsappGroupInviteRequest.getInvite()
        );
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(mapper.toResolveWhatsappGroupInviteResponse(resolution));
    }
}
