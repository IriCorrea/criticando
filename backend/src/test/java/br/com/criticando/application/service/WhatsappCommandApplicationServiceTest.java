package br.com.criticando.application.service;

import br.com.criticando.application.port.in.ProcessWhatsappCommandUseCase.IncomingWhatsappMessage;
import br.com.criticando.application.port.in.ProcessWhatsappCommandUseCase.WhatsappCommandResult;
import br.com.criticando.application.port.out.CampaignRepositoryPort;
import br.com.criticando.application.port.out.TrophyRepositoryPort;
import br.com.criticando.application.port.out.WhatsappGatewayPort;
import br.com.criticando.domain.model.Achievement;
import br.com.criticando.domain.model.Campaign;
import br.com.criticando.domain.model.CampaignSlug;
import br.com.criticando.domain.model.PlayerName;
import br.com.criticando.domain.model.Trophy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WhatsappCommandApplicationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-04T21:00:00Z");

    @Mock
    private CampaignRepositoryPort campaignRepositoryPort;

    @Mock
    private TrophyRepositoryPort trophyRepositoryPort;

    @Mock
    private WhatsappGatewayPort whatsappGatewayPort;

    private WhatsappCommandApplicationService commandService;
    private Campaign campaign;

    @BeforeEach
    void setUp() {
        MuralCommandStrategy muralStrategy = new MuralCommandStrategy(
                trophyRepositoryPort,
                whatsappGatewayPort,
                "https://criticando.app/"
        );
        commandService = new WhatsappCommandApplicationService(
                campaignRepositoryPort,
                List.of(muralStrategy)
        );
        campaign = Campaign.restore(
                "camp123",
                "narrador@gmail.com",
                "A Maldição de Strahd",
                CampaignSlug.of("a-maldicao-de-strahd-9f3a"),
                "120363044918273645@g.us",
                NOW
        );
    }

    @Test
    @DisplayName("Deve processar comando !mural enviando resumo dos últimos troféus e link direto da sala de troféus")
    void shouldExecuteMuralCommandAndSendSummaryWithDirectUrl() {
        Achievement ach = Achievement.restore(
                "ach1", "GLOBAL", "Acerto Crítico!", "20 natural",
                "https://img/1.png", "https://img/1.webp", "SYSTEM"
        );
        Trophy trophy = Trophy.award(campaign, ach, PlayerName.of("Aragorn"), "narrador@gmail.com", NOW);

        when(campaignRepositoryPort.findByWhatsappTarget("120363044918273645@g.us"))
                .thenReturn(Optional.of(campaign));
        when(trophyRepositoryPort.findByCampaignId("camp123")).thenReturn(List.of(trophy));

        WhatsappCommandResult result = commandService.processIncomingMessage(
                new IncomingWhatsappMessage("120363044918273645@g.us", "  !MURAL  ", false)
        );

        assertThat(result.processed()).isTrue();
        assertThat(result.command()).isEqualTo("!mural");

        ArgumentCaptor<String> messageCaptor = ArgumentCaptor.forClass(String.class);
        verify(whatsappGatewayPort).sendTextMessage(eq("120363044918273645@g.us"), messageCaptor.capture());

        String sentMessage = messageCaptor.getValue();
        assertThat(sentMessage)
                .contains("A Maldição de Strahd")
                .contains("Aragorn")
                .contains("Acerto Crítico!")
                .contains("https://criticando.app/mural/a-maldicao-de-strahd-9f3a");
    }

    @Test
    @DisplayName("Deve responder com mensagem amigável e link quando a campanha ainda não tiver troféus")
    void shouldSendEmptyStateMessageWithUrlWhenNoTrophiesYet() {
        when(campaignRepositoryPort.findByWhatsappTarget("120363044918273645@g.us"))
                .thenReturn(Optional.of(campaign));
        when(trophyRepositoryPort.findByCampaignId("camp123")).thenReturn(List.of());

        WhatsappCommandResult result = commandService.processIncomingMessage(
                new IncomingWhatsappMessage("120363044918273645@g.us", "!mural", false)
        );

        assertThat(result.processed()).isTrue();
        assertThat(result.message())
                .contains("Nenhum troféu foi desbloqueado ainda")
                .contains("https://criticando.app/mural/a-maldicao-de-strahd-9f3a");
    }

    @Test
    @DisplayName("Deve ignorar mensagens enviadas pelo próprio bot, textos comuns, comandos desconhecidos ou chats sem campanha")
    void shouldIgnoreFromMeNonCommandsUnknownCommandsAndUnboundChats() {
        assertThat(commandService.processIncomingMessage(
                new IncomingWhatsappMessage("120363044918273645@g.us", "!mural", true)
        ).processed()).isFalse();

        assertThat(commandService.processIncomingMessage(
                new IncomingWhatsappMessage("120363044918273645@g.us", "Boa noite pessoal!", false)
        ).processed()).isFalse();

        assertThat(commandService.processIncomingMessage(
                new IncomingWhatsappMessage("120363044918273645@g.us", "!comandoinexistente", false)
        ).processed()).isFalse();

        when(campaignRepositoryPort.findByWhatsappTarget("999999@g.us")).thenReturn(Optional.empty());
        assertThat(commandService.processIncomingMessage(
                new IncomingWhatsappMessage("999999@g.us", "!mural", false)
        ).processed()).isFalse();

        verifyNoInteractions(whatsappGatewayPort);
    }

    @Test
    @DisplayName("Deve respeitar Open/Closed Principle permitindo novas WhatsappCommandStrategy sem alterar o orquestrador")
    void shouldSupportAdditionalCustomStrategiesViaOcp() {
        WhatsappCommandStrategy customPingStrategy = new WhatsappCommandStrategy() {
            @Override
            public String commandKey() {
                return "!ping";
            }

            @Override
            public String execute(Campaign camp, IncomingWhatsappMessage msg) {
                return "pong:" + camp.id();
            }
        };

        WhatsappCommandApplicationService extensibleService = new WhatsappCommandApplicationService(
                campaignRepositoryPort,
                List.of(customPingStrategy)
        );
        when(campaignRepositoryPort.findByWhatsappTarget("120363044918273645@g.us"))
                .thenReturn(Optional.of(campaign));

        WhatsappCommandResult result = extensibleService.processIncomingMessage(
                new IncomingWhatsappMessage("120363044918273645@g.us", "!ping", false)
        );

        assertThat(result.processed()).isTrue();
        assertThat(result.command()).isEqualTo("!ping");
        assertThat(result.message()).isEqualTo("pong:camp123");
    }
}
