package br.com.criticando.infrastructure.adapter.out.whatsapp;

import br.com.criticando.application.port.in.WhatsappLifecycleUseCase;
import br.com.criticando.application.port.out.WhatsappGatewayPort;
import br.com.criticando.domain.model.GatewayStatus;

import java.time.Duration;
import java.util.Objects;

public class AutoWakeWhatsappDecorator implements WhatsappGatewayPort {

    private final WhatsappGatewayPort delegate;
    private final WhatsappLifecycleUseCase whatsappLifecycleUseCase;
    private final Duration wakeReadyTimeout;
    private final Duration pollInterval;

    public AutoWakeWhatsappDecorator(
            WhatsappGatewayPort delegate,
            WhatsappLifecycleUseCase whatsappLifecycleUseCase,
            Duration wakeReadyTimeout,
            Duration pollInterval
    ) {
        this.delegate = Objects.requireNonNull(delegate, "delegate é obrigatório.");
        this.whatsappLifecycleUseCase = Objects.requireNonNull(whatsappLifecycleUseCase, "whatsappLifecycleUseCase é obrigatório.");
        this.wakeReadyTimeout = wakeReadyTimeout != null && !wakeReadyTimeout.isNegative()
                ? wakeReadyTimeout
                : Duration.ZERO;
        this.pollInterval = pollInterval != null && !pollInterval.isNegative()
                ? pollInterval
                : Duration.ofMillis(250);
    }

    @Override
    public void sendSticker(String whatsappTarget, String stickerWebpUrl) {
        ensureAwakeAndRecordActivity();
        delegate.sendSticker(whatsappTarget, stickerWebpUrl);
    }

    @Override
    public void sendTextMessage(String whatsappTarget, String message) {
        ensureAwakeAndRecordActivity();
        delegate.sendTextMessage(whatsappTarget, message);
    }

    private void ensureAwakeAndRecordActivity() {
        GatewayStatus current = whatsappLifecycleUseCase.getStatus().status();
        if (current == GatewayStatus.SLEEPING) {
            current = whatsappLifecycleUseCase.wakeUp().status();
        } else {
            whatsappLifecycleUseCase.recordActivity();
        }

        if (current == GatewayStatus.READY || current == GatewayStatus.QR_PENDING || wakeReadyTimeout.isZero()) {
            return;
        }

        long deadlineNanos = System.nanoTime() + wakeReadyTimeout.toNanos();
        long sleepMillis = Math.max(10L, pollInterval.toMillis());

        while (System.nanoTime() < deadlineNanos) {
            try {
                Thread.sleep(sleepMillis);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return;
            }
            GatewayStatus polled = whatsappLifecycleUseCase.getStatus().status();
            if (polled == GatewayStatus.READY || polled == GatewayStatus.QR_PENDING) {
                return;
            }
        }
    }
}
