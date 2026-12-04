package br.com.criticando.infrastructure.adapter.in.webhook;

import br.com.criticando.application.port.in.ProcessWhatsappCommandUseCase;
import br.com.criticando.application.port.in.ProcessWhatsappCommandUseCase.WhatsappCommandResult;
import br.com.criticando.application.port.in.WhatsappLifecycleUseCase;
import br.com.criticando.infrastructure.adapter.in.web.api.WebhooksApi;
import br.com.criticando.infrastructure.adapter.in.web.dto.WhatsappWebhookRequest;
import br.com.criticando.infrastructure.adapter.in.web.dto.WhatsappWebhookResponse;
import br.com.criticando.infrastructure.adapter.in.web.mapper.OpenApiWebMapper;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;

@RestController
public class WhatsappWebhookController implements WebhooksApi {

    private final ProcessWhatsappCommandUseCase processWhatsappCommandUseCase;
    private final WhatsappLifecycleUseCase whatsappLifecycleUseCase;
    private final OpenApiWebMapper mapper;

    public WhatsappWebhookController(
            ProcessWhatsappCommandUseCase processWhatsappCommandUseCase,
            WhatsappLifecycleUseCase whatsappLifecycleUseCase,
            OpenApiWebMapper mapper
    ) {
        this.processWhatsappCommandUseCase = Objects.requireNonNull(processWhatsappCommandUseCase, "processWhatsappCommandUseCase é obrigatório.");
        this.whatsappLifecycleUseCase = Objects.requireNonNull(whatsappLifecycleUseCase, "whatsappLifecycleUseCase é obrigatório.");
        this.mapper = Objects.requireNonNull(mapper, "mapper é obrigatório.");
    }

    @Override
    public ResponseEntity<WhatsappWebhookResponse> receiveWhatsappWebhook(
            WhatsappWebhookRequest whatsappWebhookRequest
    ) {
        whatsappLifecycleUseCase.recordActivity();
        WhatsappCommandResult result = processWhatsappCommandUseCase.processIncomingMessage(
                mapper.toIncomingWhatsappMessage(whatsappWebhookRequest)
        );
        return ResponseEntity.ok(mapper.toWhatsappWebhookResponse(result));
    }
}
