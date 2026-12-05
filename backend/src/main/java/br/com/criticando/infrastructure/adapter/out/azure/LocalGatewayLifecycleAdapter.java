package br.com.criticando.infrastructure.adapter.out.azure;

import br.com.criticando.application.port.out.GatewayLifecyclePort;
import br.com.criticando.domain.model.GatewayStatus;

import java.util.concurrent.atomic.AtomicReference;

public class LocalGatewayLifecycleAdapter implements GatewayLifecyclePort {

    private final AtomicReference<GatewayStatus> status = new AtomicReference<>(GatewayStatus.SLEEPING);

    @Override
    public GatewayStatus wakeGateway() {
        status.set(GatewayStatus.READY);
        return GatewayStatus.READY;
    }

    @Override
    public GatewayStatus getGatewayStatus() {
        return status.get();
    }

    @Override
    public void sleepGateway() {
        status.set(GatewayStatus.SLEEPING);
    }
}
