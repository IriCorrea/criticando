package br.com.criticando.application.port.out;

import br.com.criticando.domain.model.GatewayQrState;
import br.com.criticando.domain.model.GatewayStatus;

import java.time.Instant;
import java.util.Objects;

public interface GatewayLifecyclePort {

    GatewayStatus wakeGateway();

    GatewayStatus getGatewayStatus();

    default GatewayHealthSnapshot getGatewayHealth() {
        return new GatewayHealthSnapshot(getGatewayStatus(), null);
    }

    GatewayQrState getPairingQr();

    void sleepGateway();

    record GatewayHealthSnapshot(GatewayStatus status, Instant qrUpdatedAt) {
        public GatewayHealthSnapshot {
            Objects.requireNonNull(status, "status é obrigatório.");
        }
    }
}
