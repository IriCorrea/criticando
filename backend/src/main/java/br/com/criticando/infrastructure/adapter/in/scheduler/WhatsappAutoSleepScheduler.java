package br.com.criticando.infrastructure.adapter.in.scheduler;

import br.com.criticando.application.port.in.WhatsappLifecycleUseCase;
import br.com.criticando.infrastructure.config.CriticandoProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Objects;

@Component
public class WhatsappAutoSleepScheduler {

    private static final Logger log = LoggerFactory.getLogger(WhatsappAutoSleepScheduler.class);
    private static final long DEFAULT_IDLE_HOURS = 3L;

    private final WhatsappLifecycleUseCase whatsappLifecycleUseCase;
    private final Duration maxIdleDuration;

    public WhatsappAutoSleepScheduler(
            WhatsappLifecycleUseCase whatsappLifecycleUseCase,
            CriticandoProperties properties
    ) {
        this.whatsappLifecycleUseCase = Objects.requireNonNull(whatsappLifecycleUseCase, "whatsappLifecycleUseCase é obrigatório.");
        long configuredHours = properties.whatsapp() != null && properties.whatsapp().autoSleepIdleHours() > 0
                ? properties.whatsapp().autoSleepIdleHours()
                : DEFAULT_IDLE_HOURS;
        this.maxIdleDuration = Duration.ofHours(configuredHours);
    }

    @Scheduled(fixedDelayString = "${criticando.whatsapp.auto-sleep-check-interval-ms:300000}")
    public boolean checkInactivityAndSleep() {
        try {
            boolean scaledDown = whatsappLifecycleUseCase.sleepIfIdle(maxIdleDuration);
            if (scaledDown) {
                log.info(
                        "Gateway do WhatsApp escalado para min_replicas = 0 após {}h de inatividade.",
                        maxIdleDuration.toHours()
                );
            }
            return scaledDown;
        } catch (Exception ex) {
            log.error("Falha ao executar verificação de auto-sleep do gateway do WhatsApp.", ex);
            return false;
        }
    }
}
