package br.com.criticando.domain.model;

import java.time.Instant;
import java.util.Objects;

public record GatewayQrState(
        GatewayStatus status,
        boolean connected,
        boolean qrAvailable,
        String qr,
        String qrDataUrl,
        Instant updatedAt,
        String message
) {
    public GatewayQrState {
        Objects.requireNonNull(status, "status é obrigatório.");
    }
}
