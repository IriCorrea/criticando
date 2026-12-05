package br.com.criticando.application.service;

import br.com.criticando.application.port.in.WhatsappLifecycleUseCase.WhatsappGatewaySnapshot;
import br.com.criticando.application.port.out.GatewayLifecyclePort;
import br.com.criticando.domain.model.GatewayStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WhatsappLifecycleApplicationServiceTest {

    @Mock
    private GatewayLifecyclePort gatewayLifecyclePort;

    @Test
    @DisplayName("Deve acordar o container do WhatsApp na abertura do admin e adormecer após 3 horas de inatividade")
    void shouldWakeGatewayAndAutoSleepAfterThreeHoursOfInactivity() {
        AtomicReference<Instant> currentInstant = new AtomicReference<>(Instant.parse("2026-12-04T18:00:00Z"));
        Clock mutableClock = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return currentInstant.get();
            }
        };

        WhatsappLifecycleApplicationService service = new WhatsappLifecycleApplicationService(
                gatewayLifecyclePort,
                mutableClock
        );

        when(gatewayLifecyclePort.wakeGateway()).thenReturn(GatewayStatus.STARTING);
        WhatsappGatewaySnapshot wakeSnapshot = service.wakeUp();
        assertThat(wakeSnapshot.status()).isEqualTo(GatewayStatus.STARTING);
        assertThat(wakeSnapshot.lastActivityAt()).contains(Instant.parse("2026-12-04T18:00:00Z"));

        when(gatewayLifecyclePort.getGatewayStatus()).thenReturn(GatewayStatus.READY);
        currentInstant.set(Instant.parse("2026-12-04T20:59:59Z"));
        assertThat(service.sleepIfIdle(Duration.ofHours(3))).isFalse();
        verify(gatewayLifecyclePort, never()).sleepGateway();

        currentInstant.set(Instant.parse("2026-12-04T21:00:00Z"));
        assertThat(service.sleepIfIdle(Duration.ofHours(3))).isTrue();
        verify(gatewayLifecyclePort).sleepGateway();
    }

    @Test
    @DisplayName("Não deve chamar sleepGateway quando o container já estiver em SLEEPING")
    void shouldNotSleepWhenAlreadySleeping() {
        WhatsappLifecycleApplicationService service = new WhatsappLifecycleApplicationService(
                gatewayLifecyclePort,
                Clock.fixed(Instant.parse("2026-12-04T18:00:00Z"), ZoneOffset.UTC)
        );
        when(gatewayLifecyclePort.getGatewayStatus()).thenReturn(GatewayStatus.SLEEPING);

        assertThat(service.sleepIfIdle(Duration.ofHours(3))).isFalse();
        verify(gatewayLifecyclePort, never()).sleepGateway();
    }
}
