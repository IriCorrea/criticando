package br.com.criticando.infrastructure.adapter.out.azure;

import br.com.criticando.application.port.out.GatewayLifecyclePort;
import br.com.criticando.domain.model.GatewayQrState;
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
    public GatewayQrState getPairingQr() {
        GatewayStatus current = status.get();
        boolean connected = current == GatewayStatus.READY;
        String message = connected
                ? "WhatsApp já está conectado no ambiente local."
                : "Gateway local sem QR Code pendente no momento.";
        return new GatewayQrState(current, connected, false, null, null, null, message);
    }

    @Override
    public void sleepGateway() {
        status.set(GatewayStatus.SLEEPING);
    }
}
