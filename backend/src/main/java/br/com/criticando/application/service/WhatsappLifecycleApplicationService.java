package br.com.criticando.application.service;

import br.com.criticando.application.port.in.WhatsappLifecycleUseCase;
import br.com.criticando.application.port.out.GatewayLifecyclePort;
import br.com.criticando.application.port.out.GatewayLifecyclePort.GatewayHealthSnapshot;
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
    private final AtomicReference<GatewayStatus> lastObservedStatus;

    public WhatsappLifecycleApplicationService(GatewayLifecyclePort gatewayLifecyclePort) {
        this(gatewayLifecyclePort, Clock.systemUTC());
    }

    public WhatsappLifecycleApplicationService(GatewayLifecyclePort gatewayLifecyclePort, Clock clock) {
        this.gatewayLifecyclePort = Objects.requireNonNull(gatewayLifecyclePort, "gatewayLifecyclePort é obrigatório.");
        this.clock = Objects.requireNonNull(clock, "clock é obrigatório.");
        this.lastActivityAt = new AtomicReference<>();
        this.lastObservedStatus = new AtomicReference<>();
    }

    @Override
    public WhatsappGatewaySnapshot wakeUp() {
        Instant now = Instant.now(clock);
        advanceLastActivityAt(now);
        GatewayStatus status = gatewayLifecyclePort.wakeGateway();
        lastObservedStatus.set(status);
        return new WhatsappGatewaySnapshot(status, Optional.ofNullable(lastActivityAt.get()));
    }

    @Override
    public WhatsappGatewaySnapshot getStatus() {
        GatewayHealthSnapshot health = fetchGatewayHealth();
        GatewayStatus currentStatus = health.status();
        GatewayStatus previousStatus = lastObservedStatus.getAndSet(currentStatus);
        Instant now = Instant.now(clock);

        if (currentStatus == GatewayStatus.QR_PENDING) {
            if (health.qrUpdatedAt() != null) {
                advanceLastActivityAt(health.qrUpdatedAt());
            }
            if (previousStatus != GatewayStatus.QR_PENDING || lastActivityAt.get() == null) {
                advanceLastActivityAt(now);
            }
        } else if (currentStatus == GatewayStatus.READY) {
            if ((previousStatus != null && previousStatus != GatewayStatus.READY) || lastActivityAt.get() == null) {
                advanceLastActivityAt(now);
            }
        } else if (currentStatus == GatewayStatus.STARTING && lastActivityAt.get() == null) {
            advanceLastActivityAt(now);
        }

        return new WhatsappGatewaySnapshot(currentStatus, Optional.ofNullable(lastActivityAt.get()));
    }

    @Override
    public GatewayQrState getPairingQr() {
        GatewayQrState qrState = gatewayLifecyclePort.getPairingQr();
        lastObservedStatus.set(qrState.status());

        if (qrState.status() != GatewayStatus.SLEEPING) {
            advanceLastActivityAt(Instant.now(clock));
            if (qrState.updatedAt() != null) {
                advanceLastActivityAt(qrState.updatedAt());
            }
        }
        return qrState;
    }

    @Override
    public void recordActivity() {
        advanceLastActivityAt(Instant.now(clock));
    }

    @Override
    public boolean sleepIfIdle(Duration maxIdleDuration) {
        if (maxIdleDuration == null || maxIdleDuration.isNegative() || maxIdleDuration.isZero()) {
            throw new DomainException("O tempo máximo de inatividade para auto-sleep deve ser positivo.");
        }

        GatewayStatus currentStatus = gatewayLifecyclePort.getGatewayStatus();
        if (currentStatus == GatewayStatus.SLEEPING) {
            lastObservedStatus.set(GatewayStatus.SLEEPING);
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
            lastObservedStatus.set(GatewayStatus.SLEEPING);
            return true;
        }
        return false;
    }

    private GatewayHealthSnapshot fetchGatewayHealth() {
        GatewayHealthSnapshot health = gatewayLifecyclePort.getGatewayHealth();
        if (health != null) {
            return health;
        }
        return new GatewayHealthSnapshot(gatewayLifecyclePort.getGatewayStatus(), null);
    }

    private void advanceLastActivityAt(Instant candidate) {
        if (candidate == null) {
            return;
        }
        lastActivityAt.accumulateAndGet(
                candidate,
                (current, incoming) -> current == null || incoming.isAfter(current) ? incoming : current
        );
    }
}
