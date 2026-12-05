package br.com.criticando.application.port.out;

import br.com.criticando.domain.model.GatewayStatus;

public interface GatewayLifecyclePort {

    GatewayStatus wakeGateway();

    GatewayStatus getGatewayStatus();

    void sleepGateway();
}
