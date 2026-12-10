package br.com.criticando.application.port.in;

import br.com.criticando.domain.model.GatewayQrState;
import br.com.criticando.domain.model.GatewayStatus;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

public interface WhatsappLifecycleUseCase {

    WhatsappGatewaySnapshot wakeUp();

    WhatsappGatewaySnapshot getStatus();

    GatewayQrState getPairingQr();

    void recordActivity();

    boolean sleepIfIdle(Duration maxIdleDuration);

    record WhatsappGatewaySnapshot(
            GatewayStatus status,
            Optional<Instant> lastActivityAt
    ) {
    }
}
