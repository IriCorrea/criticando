package br.com.criticando.application.service;

import br.com.criticando.application.port.in.WhatsappLifecycleUseCase;
import br.com.criticando.application.port.out.GatewayLifecyclePort;
import br.com.criticando.domain.exception.DomainException;
import br.com.criticando.domain.model.GatewayQrState;
import br.com.criticando.domain.model.GatewayStatus;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

public class WhatsappLifecycleApplicationService implements WhatsappLifecycleUseCase {

    private final GatewayLifecyclePort gatewayLifecyclePort;
    private final Clock clock;
    private final AtomicReference<Instant> lastActivityAt;

    public WhatsappLifecycleApplicationService(GatewayLifecyclePort gatewayLifecyclePort) {
        this(gatewayLifecyclePort, Clock.systemUTC());
    }

    public WhatsappLifecycleApplicationService(GatewayLifecyclePort gatewayLifecyclePort, Clock clock) {
        this.gatewayLifecyclePort = Objects.requireNonNull(gatewayLifecyclePort, "gatewayLifecyclePort é obrigatório.");
        this.clock = Objects.requireNonNull(clock, "clock é obrigatório.");
        this.lastActivityAt = new AtomicReference<>();
    }

    @Override
    public WhatsappGatewaySnapshot wakeUp() {
        Instant now = Instant.now(clock);
        lastActivityAt.set(now);
        GatewayStatus status = gatewayLifecyclePort.wakeGateway();
        return new WhatsappGatewaySnapshot(status, Optional.of(now));
    }

    @Override
    public WhatsappGatewaySnapshot getStatus() {
        GatewayStatus currentStatus = gatewayLifecyclePort.getGatewayStatus();
        return new WhatsappGatewaySnapshot(currentStatus, Optional.ofNullable(lastActivityAt.get()));
    }

    @Override
    public GatewayQrState getPairingQr() {
        return gatewayLifecyclePort.getPairingQr();
    }

    @Override
    public void recordActivity() {
        lastActivityAt.set(Instant.now(clock));
    }

    @Override
    public boolean sleepIfIdle(Duration maxIdleDuration) {
        if (maxIdleDuration == null || maxIdleDuration.isNegative() || maxIdleDuration.isZero()) {
            throw new DomainException("O tempo máximo de inatividade para auto-sleep deve ser positivo.");
        }

        GatewayStatus currentStatus = gatewayLifecyclePort.getGatewayStatus();
        if (currentStatus == GatewayStatus.SLEEPING) {
            return false;
        }

        Instant now = Instant.now(clock);
        Instant lastActivity = lastActivityAt.get();
        if (lastActivity == null) {
            lastActivityAt.compareAndSet(null, now);
            return false;
        }

        Duration idleTime = Duration.between(lastActivity, now);
        if (idleTime.compareTo(maxIdleDuration) >= 0) {
            gatewayLifecyclePort.sleepGateway();
            return true;
        }
        return false;
    }
}
