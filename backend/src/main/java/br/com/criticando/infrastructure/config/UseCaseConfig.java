package br.com.criticando.infrastructure.config;

import br.com.criticando.application.port.in.AwardTrophyUseCase;
import br.com.criticando.application.port.in.ManageAchievementUseCase;
import br.com.criticando.application.port.in.ManageCampaignUseCase;
import br.com.criticando.application.port.in.ProcessWhatsappCommandUseCase;
import br.com.criticando.application.port.in.QueryPublicMuralUseCase;
import br.com.criticando.application.port.in.ResolveWhatsappGroupInviteUseCase;
import br.com.criticando.application.port.in.WhatsappLifecycleUseCase;
import br.com.criticando.application.port.out.AchievementRepositoryPort;
import br.com.criticando.application.port.out.CampaignRepositoryPort;
import br.com.criticando.application.port.out.GatewayLifecyclePort;
import br.com.criticando.application.port.out.MediaStoragePort;
import br.com.criticando.application.port.out.StickerConverterPort;
import br.com.criticando.application.port.out.TrophyRepositoryPort;
import br.com.criticando.application.port.out.WhatsappGatewayPort;
import br.com.criticando.application.service.AchievementApplicationService;
import br.com.criticando.application.service.AwardTrophyApplicationService;
import br.com.criticando.application.service.CampaignApplicationService;
import br.com.criticando.application.service.MuralCommandStrategy;
import br.com.criticando.application.service.PublicMuralQueryService;
import br.com.criticando.application.service.WhatsappCommandApplicationService;
import br.com.criticando.application.service.WhatsappCommandStrategy;
import br.com.criticando.application.service.WhatsappGroupInviteApplicationService;
import br.com.criticando.application.service.WhatsappLifecycleApplicationService;
import br.com.criticando.infrastructure.adapter.out.whatsapp.AutoWakeWhatsappDecorator;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

@Configuration
@EnableConfigurationProperties(CriticandoProperties.class)
public class UseCaseConfig {

    @Bean
    @ConditionalOnMissingBean(Clock.class)
    public Clock systemClock() {
        return Clock.systemUTC();
    }

    @Bean
    public WhatsappLifecycleUseCase whatsappLifecycleUseCase(
            GatewayLifecyclePort gatewayLifecyclePort,
            Clock clock
    ) {
        return new WhatsappLifecycleApplicationService(gatewayLifecyclePort, clock);
    }

    @Bean
    @Primary
    public WhatsappGatewayPort whatsappGatewayPort(
            @Qualifier("rawWhatsappGatewayAdapter") WhatsappGatewayPort rawGatewayAdapter,
            WhatsappLifecycleUseCase whatsappLifecycleUseCase,
            CriticandoProperties properties
    ) {
        long timeoutMs = properties.whatsapp() != null ? properties.whatsapp().wakeReadyTimeoutMs() : 0L;
        long pollMs = properties.whatsapp() != null ? properties.whatsapp().wakePollIntervalMs() : 250L;
        return new AutoWakeWhatsappDecorator(
                rawGatewayAdapter,
                whatsappLifecycleUseCase,
                Duration.ofMillis(Math.max(0L, timeoutMs)),
                Duration.ofMillis(Math.max(0L, pollMs))
        );
    }

    @Bean
    public ResolveWhatsappGroupInviteUseCase resolveWhatsappGroupInviteUseCase(
            WhatsappGatewayPort whatsappGatewayPort
    ) {
        return new WhatsappGroupInviteApplicationService(whatsappGatewayPort);
    }

    @Bean
    public ManageCampaignUseCase manageCampaignUseCase(
            CampaignRepositoryPort campaignRepositoryPort,
            ResolveWhatsappGroupInviteUseCase resolveWhatsappGroupInviteUseCase,
            AchievementRepositoryPort achievementRepositoryPort,
            TrophyRepositoryPort trophyRepositoryPort,
            Clock clock
    ) {
        return new CampaignApplicationService(
                campaignRepositoryPort,
                resolveWhatsappGroupInviteUseCase,
                achievementRepositoryPort,
                trophyRepositoryPort,
                clock
        );
    }

    @Bean
    public ManageAchievementUseCase manageAchievementUseCase(
            CampaignRepositoryPort campaignRepositoryPort,
            AchievementRepositoryPort achievementRepositoryPort,
            StickerConverterPort stickerConverterPort,
            MediaStoragePort mediaStoragePort
    ) {
        return new AchievementApplicationService(
                campaignRepositoryPort,
                achievementRepositoryPort,
                stickerConverterPort,
                mediaStoragePort
        );
    }

    @Bean
    public AwardTrophyUseCase awardTrophyUseCase(
            CampaignRepositoryPort campaignRepositoryPort,
            AchievementRepositoryPort achievementRepositoryPort,
            TrophyRepositoryPort trophyRepositoryPort,
            WhatsappGatewayPort whatsappGatewayPort,
            Clock clock
    ) {
        return new AwardTrophyApplicationService(
                campaignRepositoryPort,
                achievementRepositoryPort,
                trophyRepositoryPort,
                whatsappGatewayPort,
                clock
        );
    }

    @Bean
    public QueryPublicMuralUseCase queryPublicMuralUseCase(
            CampaignRepositoryPort campaignRepositoryPort,
            TrophyRepositoryPort trophyRepositoryPort
    ) {
        return new PublicMuralQueryService(campaignRepositoryPort, trophyRepositoryPort);
    }

    @Bean
    public WhatsappCommandStrategy muralCommandStrategy(
            TrophyRepositoryPort trophyRepositoryPort,
            WhatsappGatewayPort whatsappGatewayPort,
            CriticandoProperties properties
    ) {
        return new MuralCommandStrategy(
                trophyRepositoryPort,
                whatsappGatewayPort,
                properties.whatsapp().publicMuralBaseUrl()
        );
    }

    @Bean
    public ProcessWhatsappCommandUseCase processWhatsappCommandUseCase(
            CampaignRepositoryPort campaignRepositoryPort,
            List<WhatsappCommandStrategy> strategies
    ) {
        return new WhatsappCommandApplicationService(campaignRepositoryPort, strategies);
    }
}
