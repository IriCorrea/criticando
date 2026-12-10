package br.com.criticando.application.service;

import br.com.criticando.application.port.in.WhatsappLifecycleUseCase.WhatsappGatewaySnapshot;
import br.com.criticando.application.port.out.GatewayLifecyclePort;
import br.com.criticando.application.port.out.GatewayLifecyclePort.GatewayHealthSnapshot;
import br.com.criticando.domain.model.GatewayQrState;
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
        Clock mutableClock = mutableClock(currentInstant);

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
    @DisplayName("Deve atualizar lastActivityAt nas transições STARTING->QR_PENDING->READY, rotação de qrUpdatedAt e consulta de /qr sem quebrar o auto-sleep em READY estável")
    void shouldUpdateLastActivityAtOnTransitionsAndQrUpdatesWithoutResettingSteadyReadyIdleTimer() {
        AtomicReference<Instant> currentInstant = new AtomicReference<>(Instant.parse("2026-12-10T14:41:22Z"));
        WhatsappLifecycleApplicationService service = new WhatsappLifecycleApplicationService(
                gatewayLifecyclePort,
                mutableClock(currentInstant)
        );

        when(gatewayLifecyclePort.wakeGateway()).thenReturn(GatewayStatus.STARTING);
        WhatsappGatewaySnapshot wake = service.wakeUp();
        assertThat(wake.status()).isEqualTo(GatewayStatus.STARTING);
        assertThat(wake.lastActivityAt()).contains(Instant.parse("2026-12-10T14:41:22Z"));

        // 1. Transição STARTING -> QR_PENDING com qrUpdatedAt mais recente
        currentInstant.set(Instant.parse("2026-12-10T14:41:35Z"));
        when(gatewayLifecyclePort.getGatewayHealth()).thenReturn(
                new GatewayHealthSnapshot(GatewayStatus.QR_PENDING, Instant.parse("2026-12-10T14:41:30Z"))
        );
        WhatsappGatewaySnapshot qrPending = service.getStatus();
        assertThat(qrPending.status()).isEqualTo(GatewayStatus.QR_PENDING);
        assertThat(qrPending.lastActivityAt()).contains(Instant.parse("2026-12-10T14:41:35Z"));

        // 2. Rotação de QR Code com qrUpdatedAt posterior atualiza lastActivityAt
        currentInstant.set(Instant.parse("2026-12-10T14:42:10Z"));
        when(gatewayLifecyclePort.getGatewayHealth()).thenReturn(
                new GatewayHealthSnapshot(GatewayStatus.QR_PENDING, Instant.parse("2026-12-10T14:42:05Z"))
        );
        WhatsappGatewaySnapshot rotatedQr = service.getStatus();
        assertThat(rotatedQr.status()).isEqualTo(GatewayStatus.QR_PENDING);
        assertThat(rotatedQr.lastActivityAt()).contains(Instant.parse("2026-12-10T14:42:05Z"));

        // 3. Consulta explícita de /qr atualiza lastActivityAt
        currentInstant.set(Instant.parse("2026-12-10T14:42:20Z"));
        when(gatewayLifecyclePort.getPairingQr()).thenReturn(new GatewayQrState(
                GatewayStatus.QR_PENDING,
                false,
                true,
                "2@qr-code",
                "data:image/png;base64,AAA",
                Instant.parse("2026-12-10T14:42:05Z"),
                null
        ));
        service.getPairingQr();

        // 4. Transição QR_PENDING -> READY atualiza lastActivityAt
        currentInstant.set(Instant.parse("2026-12-10T14:43:00Z"));
        when(gatewayLifecyclePort.getGatewayHealth()).thenReturn(
                new GatewayHealthSnapshot(GatewayStatus.READY, null)
        );
        WhatsappGatewaySnapshot readyFirst = service.getStatus();
        assertThat(readyFirst.status()).isEqualTo(GatewayStatus.READY);
        assertThat(readyFirst.lastActivityAt()).contains(Instant.parse("2026-12-10T14:43:00Z"));

        // 5. Polling contínuo em READY estável NÃO reseta lastActivityAt (auto-sleep de 3h continua válido)
        currentInstant.set(Instant.parse("2026-12-10T17:42:00Z"));
        WhatsappGatewaySnapshot readySteady = service.getStatus();
        assertThat(readySteady.status()).isEqualTo(GatewayStatus.READY);
        assertThat(readySteady.lastActivityAt()).contains(Instant.parse("2026-12-10T14:43:00Z"));

        when(gatewayLifecyclePort.getGatewayStatus()).thenReturn(GatewayStatus.READY);
        currentInstant.set(Instant.parse("2026-12-10T17:43:00Z"));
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

    private static Clock mutableClock(AtomicReference<Instant> currentInstant) {
        return new Clock() {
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
    }
}
