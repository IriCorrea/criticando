package br.com.criticando.infrastructure.adapter.out.azure;

import br.com.criticando.application.port.in.WhatsappLifecycleUseCase;
import br.com.criticando.application.port.out.WhatsappGatewayPort;
import br.com.criticando.application.service.WhatsappLifecycleApplicationService;
import br.com.criticando.domain.model.GatewayQrState;
import br.com.criticando.domain.model.GatewayStatus;
import br.com.criticando.infrastructure.adapter.in.scheduler.WhatsappAutoSleepScheduler;
import br.com.criticando.infrastructure.adapter.out.whatsapp.AutoWakeWhatsappDecorator;
import br.com.criticando.infrastructure.adapter.out.whatsapp.EvolutionWhatsappAdapter;
import br.com.criticando.infrastructure.config.CriticandoProperties;
import com.azure.core.credential.AccessToken;
import com.azure.core.credential.TokenCredential;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class WhatsappAndArmLifecycleAdaptersTest {

    private static final String ARM_URI =
            "https://management.azure.com/subscriptions/sub-001/resourceGroups/rg-test/providers/Microsoft.App/containerApps/ca-whatsapp?api-version=2024-03-01";

    private static CriticandoProperties buildProperties() {
        return new CriticandoProperties(
                new CriticandoProperties.Security("client-id", "https://accounts.google.com", "https://www.googleapis.com/oauth2/v3/certs", "wh-key", List.of()),
                new CriticandoProperties.Cosmos(false, "", "", "criticando-db", "campaigns", "achievements", "trophy_history"),
                new CriticandoProperties.Storage(false, "", "", "achievements", "http://localhost:8080/local"),
                new CriticandoProperties.Whatsapp("http://whatsapp-gateway.internal:3001", "wa-secret-key", "https://criticando.example.test", 3L, 300000L, 50L, 10L, false),
                new CriticandoProperties.AzureArm(true, "https://management.azure.com", "sub-001", "rg-test", "ca-whatsapp", "2024-03-01", "https://management.azure.com/.default"),
                new CriticandoProperties.Seeder(false)
        );
    }

    @Test
    @DisplayName("AzureContainerAppsLifecycleAdapter deve escalar minReplicas 0->1 (wake) e 1->0 (sleep) via Managed Identity")
    void shouldWakeAndSleepContainerAppViaArm() {
        RestClient.Builder armBuilder = RestClient.builder();
        RestClient.Builder gwBuilder = RestClient.builder();
        MockRestServiceServer armServer = MockRestServiceServer.bindTo(armBuilder).build();
        MockRestServiceServer gwServer = MockRestServiceServer.bindTo(gwBuilder).build();

        TokenCredential credential = mock(TokenCredential.class);
        when(credential.getTokenSync(any())).thenReturn(new AccessToken("managed-identity-token", OffsetDateTime.now().plusHours(1)));

        AzureContainerAppsLifecycleAdapter adapter = new AzureContainerAppsLifecycleAdapter(
                armBuilder,
                gwBuilder,
                credential,
                new ObjectMapper(),
                buildProperties()
        );

        String sleepingAppJson = """
                {
                  "properties": {
                    "template": {
                      "containers": [{"name": "whatsapp-gateway", "image": "ghcr.io/example/wa:latest"}],
                      "scale": {"minReplicas": 0, "maxReplicas": 1}
                    }
                  }
                }
                """;

        armServer.expect(requestTo(ARM_URI))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer managed-identity-token"))
                .andRespond(withSuccess(sleepingAppJson, MediaType.APPLICATION_JSON));

        assertThat(adapter.getGatewayStatus()).isEqualTo(GatewayStatus.SLEEPING);
        armServer.verify();

        armServer.reset();
        gwServer.reset();

        armServer.expect(requestTo(ARM_URI))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(sleepingAppJson, MediaType.APPLICATION_JSON));

        armServer.expect(requestTo(ARM_URI))
                .andExpect(method(HttpMethod.PATCH))
                .andExpect(content().string(containsString("\"minReplicas\":1")))
                .andExpect(content().string(containsString("\"whatsapp-gateway\"")))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        gwServer.expect(requestTo("http://whatsapp-gateway.internal:3001/health"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Api-Key", "wa-secret-key"))
                .andRespond(withSuccess("{\"status\":\"READY\",\"connected\":true}", MediaType.APPLICATION_JSON));

        assertThat(adapter.wakeGateway()).isEqualTo(GatewayStatus.READY);
        armServer.verify();
        gwServer.verify();

        armServer.reset();
        String awakeAppJson = """
                {
                  "properties": {
                    "template": {
                      "containers": [{"name": "whatsapp-gateway", "image": "ghcr.io/example/wa:latest"}],
                      "scale": {"minReplicas": 1, "maxReplicas": 1}
                    }
                  }
                }
                """;

        armServer.expect(requestTo(ARM_URI))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(awakeAppJson, MediaType.APPLICATION_JSON));

        armServer.expect(requestTo(ARM_URI))
                .andExpect(method(HttpMethod.PATCH))
                .andExpect(content().string(containsString("\"minReplicas\":0")))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        adapter.sleepGateway();
        armServer.verify();
    }

    @Test
    @DisplayName("AzureContainerAppsLifecycleAdapter deve distinguir QR_PENDING no healthcheck e mapear /qr (SLEEPING, 200, 409 e 204)")
    void shouldExposeQrPendingStatusAndPairingQrState() {
        RestClient.Builder armBuilder = RestClient.builder();
        RestClient.Builder gwBuilder = RestClient.builder();
        MockRestServiceServer armServer = MockRestServiceServer.bindTo(armBuilder).build();
        MockRestServiceServer gwServer = MockRestServiceServer.bindTo(gwBuilder).build();

        TokenCredential credential = mock(TokenCredential.class);
        when(credential.getTokenSync(any())).thenReturn(new AccessToken("managed-identity-token", OffsetDateTime.now().plusHours(1)));

        AzureContainerAppsLifecycleAdapter adapter = new AzureContainerAppsLifecycleAdapter(
                armBuilder,
                gwBuilder,
                credential,
                new ObjectMapper(),
                buildProperties()
        );

        String sleepingAppJson = """
                {
                  "properties": {
                    "template": {
                      "scale": {"minReplicas": 0, "maxReplicas": 1}
                    }
                  }
                }
                """;
        String awakeAppJson = """
                {
                  "properties": {
                    "template": {
                      "scale": {"minReplicas": 1, "maxReplicas": 1}
                    }
                  }
                }
                """;

        // 1. minReplicas=0 -> getPairingQr retorna SLEEPING sem chamar o gateway
        armServer.expect(requestTo(ARM_URI))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(sleepingAppJson, MediaType.APPLICATION_JSON));

        GatewayQrState sleepingQr = adapter.getPairingQr();
        assertThat(sleepingQr.status()).isEqualTo(GatewayStatus.SLEEPING);
        assertThat(sleepingQr.connected()).isFalse();
        assertThat(sleepingQr.qrAvailable()).isFalse();
        armServer.verify();

        // 2. minReplicas=1 e /health com QR_PENDING -> getGatewayStatus retorna QR_PENDING
        armServer.reset();
        gwServer.reset();

        armServer.expect(requestTo(ARM_URI))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(awakeAppJson, MediaType.APPLICATION_JSON));

        gwServer.expect(requestTo("http://whatsapp-gateway.internal:3001/health"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Api-Key", "wa-secret-key"))
                .andRespond(withSuccess("{\"status\":\"QR_PENDING\",\"connected\":false,\"qrAvailable\":true}", MediaType.APPLICATION_JSON));

        assertThat(adapter.getGatewayStatus()).isEqualTo(GatewayStatus.QR_PENDING);
        armServer.verify();
        gwServer.verify();

        // 3. /qr retorna 200 com QR Code pendente
        armServer.reset();
        gwServer.reset();

        armServer.expect(requestTo(ARM_URI))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(awakeAppJson, MediaType.APPLICATION_JSON));

        gwServer.expect(requestTo("http://whatsapp-gateway.internal:3001/qr"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Api-Key", "wa-secret-key"))
                .andRespond(withSuccess("""
                        {
                          "status": "QR_PENDING",
                          "connected": false,
                          "qrAvailable": true,
                          "qr": "2@mock-qr-payload",
                          "qrDataUrl": "data:image/png;base64,iVBORw0KGgo=",
                          "updatedAt": "2026-12-10T11:30:00Z",
                          "message": "Escaneie o QR Code no WhatsApp."
                        }
                        """, MediaType.APPLICATION_JSON));

        GatewayQrState pendingQr = adapter.getPairingQr();
        assertThat(pendingQr.status()).isEqualTo(GatewayStatus.QR_PENDING);
        assertThat(pendingQr.connected()).isFalse();
        assertThat(pendingQr.qrAvailable()).isTrue();
        assertThat(pendingQr.qr()).isEqualTo("2@mock-qr-payload");
        assertThat(pendingQr.qrDataUrl()).startsWith("data:image/png;base64,");
        assertThat(pendingQr.updatedAt()).isEqualTo(Instant.parse("2026-12-10T11:30:00Z"));
        armServer.verify();
        gwServer.verify();

        // 4. /qr retorna 409 Conflict quando já conectado
        armServer.reset();
        gwServer.reset();

        armServer.expect(requestTo(ARM_URI))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(awakeAppJson, MediaType.APPLICATION_JSON));

        gwServer.expect(requestTo("http://whatsapp-gateway.internal:3001/qr"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Api-Key", "wa-secret-key"))
                .andRespond(withStatus(HttpStatus.CONFLICT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"status\":\"READY\",\"connected\":true,\"qrAvailable\":false,\"message\":\"WhatsApp já está conectado.\"}"));

        GatewayQrState readyQr = adapter.getPairingQr();
        assertThat(readyQr.status()).isEqualTo(GatewayStatus.READY);
        assertThat(readyQr.connected()).isTrue();
        assertThat(readyQr.qrAvailable()).isFalse();
        assertThat(readyQr.qr()).isNull();
        assertThat(readyQr.qrDataUrl()).isNull();
        armServer.verify();
        gwServer.verify();

        // 5. /qr retorna 204 No Content quando ainda inicializando
        armServer.reset();
        gwServer.reset();

        armServer.expect(requestTo(ARM_URI))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(awakeAppJson, MediaType.APPLICATION_JSON));

        gwServer.expect(requestTo("http://whatsapp-gateway.internal:3001/qr"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Api-Key", "wa-secret-key"))
                .andExpect(header("x-gateway-token", "wa-secret-key"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        GatewayQrState startingQr = adapter.getPairingQr();
        assertThat(startingQr.status()).isEqualTo(GatewayStatus.STARTING);
        assertThat(startingQr.connected()).isFalse();
        assertThat(startingQr.qrAvailable()).isFalse();
        armServer.verify();
        gwServer.verify();

        // 6. Fallback automático para properties.configuration.ingress.fqdn do ARM quando WHATSAPP_GATEWAY_URL falha (ex.: 502)
        armServer.reset();
        gwServer.reset();

        String awakeAppWithLiveFqdnJson = """
                {
                  "properties": {
                    "configuration": {
                      "ingress": {
                        "fqdn": "ca-criticando-whatsapp-prod.internal.wittypebble-34523623.brazilsouth.azurecontainerapps.io"
                      }
                    },
                    "template": {
                      "scale": {"minReplicas": 1, "maxReplicas": 1}
                    }
                  }
                }
                """;

        armServer.expect(requestTo(ARM_URI))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(awakeAppWithLiveFqdnJson, MediaType.APPLICATION_JSON));

        gwServer.expect(requestTo("http://whatsapp-gateway.internal:3001/health"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Api-Key", "wa-secret-key"))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY).body("upstream unavailable"));

        gwServer.expect(requestTo("https://ca-criticando-whatsapp-prod.internal.wittypebble-34523623.brazilsouth.azurecontainerapps.io/health"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Api-Key", "wa-secret-key"))
                .andExpect(header("x-gateway-token", "wa-secret-key"))
                .andRespond(withSuccess("""
                        {
                          "status": "QR_PENDING",
                          "connected": false,
                          "qrAvailable": true,
                          "qrUpdatedAt": "2026-12-10T14:45:00Z"
                        }
                        """, MediaType.APPLICATION_JSON));

        var fallbackHealth = adapter.getGatewayHealth();
        assertThat(fallbackHealth.status()).isEqualTo(GatewayStatus.QR_PENDING);
        assertThat(fallbackHealth.qrUpdatedAt()).isEqualTo(Instant.parse("2026-12-10T14:45:00Z"));
        armServer.verify();
        gwServer.verify();
    }

    @Test
    @DisplayName("EvolutionWhatsappAdapter deve enviar Sticker WebP e mensagem de texto autenticados por X-Api-Key")
    void shouldSendStickerAndTextToWhatsappGateway() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        EvolutionWhatsappAdapter adapter = new EvolutionWhatsappAdapter(builder, buildProperties());

        server.expect(requestTo("http://whatsapp-gateway.internal:3001/api/messages/sticker"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Api-Key", "wa-secret-key"))
                .andExpect(content().string(containsString("1203630449@g.us")))
                .andExpect(content().string(containsString("https://media.example.test/sticker.webp")))
                .andRespond(withSuccess("{\"sent\":true}", MediaType.APPLICATION_JSON));

        server.expect(requestTo("http://whatsapp-gateway.internal:3001/api/messages/text"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Api-Key", "wa-secret-key"))
                .andExpect(content().string(containsString("Conquista Desbloqueada")))
                .andRespond(withSuccess("{\"sent\":true}", MediaType.APPLICATION_JSON));

        adapter.sendSticker("1203630449@g.us", "https://media.example.test/sticker.webp");
        adapter.sendTextMessage("1203630449@g.us", "Conquista Desbloqueada!");

        server.verify();
    }

    @Test
    @DisplayName("AutoWakeWhatsappDecorator e WhatsappAutoSleepScheduler devem acordar sob demanda e hibernar após 3h sem atividade")
    void shouldAutoWakeBeforeSendingAndAutoSleepAfterThreeHoursOfInactivity() {
        AtomicReference<Instant> currentInstant = new AtomicReference<>(Instant.parse("2026-12-04T18:00:00Z"));
        Clock mutableClock = new Clock() {
            @Override
            public ZoneOffset getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return currentInstant.get();
            }
        };

        LocalGatewayLifecycleAdapter lifecyclePort = new LocalGatewayLifecycleAdapter();
        WhatsappLifecycleUseCase lifecycleUseCase = new WhatsappLifecycleApplicationService(lifecyclePort, mutableClock);
        WhatsappGatewayPort rawDelegate = mock(WhatsappGatewayPort.class);

        AutoWakeWhatsappDecorator decorator = new AutoWakeWhatsappDecorator(
                rawDelegate,
                lifecycleUseCase,
                Duration.ofMillis(20),
                Duration.ofMillis(5)
        );
        WhatsappAutoSleepScheduler scheduler = new WhatsappAutoSleepScheduler(lifecycleUseCase, buildProperties());

        assertThat(lifecycleUseCase.getStatus().status()).isEqualTo(GatewayStatus.SLEEPING);

        decorator.sendSticker("120363000@g.us", "https://media.example.test/s.webp");
        verify(rawDelegate).sendSticker("120363000@g.us", "https://media.example.test/s.webp");
        assertThat(lifecycleUseCase.getStatus().status()).isEqualTo(GatewayStatus.READY);

        // Após 2h59m de inatividade -> NÃO deve hibernar
        currentInstant.set(Instant.parse("2026-12-04T20:59:00Z"));
        assertThat(scheduler.checkInactivityAndSleep()).isFalse();
        assertThat(lifecycleUseCase.getStatus().status()).isEqualTo(GatewayStatus.READY);

        // Após 3h00m de inatividade -> DEVE hibernar (min_replicas = 0)
        currentInstant.set(Instant.parse("2026-12-04T21:00:01Z"));
        assertThat(scheduler.checkInactivityAndSleep()).isTrue();
        assertThat(lifecycleUseCase.getStatus().status()).isEqualTo(GatewayStatus.SLEEPING);
    }

    @Test
    @DisplayName("AutoWakeWhatsappDecorator deve falhar rapidamente com DomainException quando o gateway estiver em QR_PENDING")
    void shouldFailFastWhenAutoWakeDetectsQrPending() {
        WhatsappLifecycleUseCase lifecycleUseCase = mock(WhatsappLifecycleUseCase.class);
        WhatsappGatewayPort rawDelegate = mock(WhatsappGatewayPort.class);

        when(lifecycleUseCase.getStatus()).thenReturn(
                new WhatsappLifecycleUseCase.WhatsappGatewaySnapshot(GatewayStatus.QR_PENDING, java.util.Optional.of(Instant.now()))
        );

        AutoWakeWhatsappDecorator decorator = new AutoWakeWhatsappDecorator(
                rawDelegate,
                lifecycleUseCase,
                Duration.ofSeconds(15),
                Duration.ofMillis(100)
        );

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> decorator.sendTextMessage("120363000@g.us", "Olá")
        )
                .isInstanceOf(br.com.criticando.domain.exception.WhatsappGatewayStateException.class)
                .hasMessageContaining("QR_PENDING");

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> decorator.resolveGroupInvite("https://chat.whatsapp.com/AbCdEf1234567890")
        )
                .isInstanceOf(br.com.criticando.domain.exception.WhatsappGatewayStateException.class)
                .hasMessageContaining("QR_PENDING");

        org.mockito.Mockito.verifyNoInteractions(rawDelegate);
    }

    @Test
    @DisplayName("EvolutionWhatsappAdapter deve resolver convite via POST /api/groups/resolve-invite e mapear 409 e 400")
    void shouldResolveGroupInviteAndMapErrorsInEvolutionAdapter() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        EvolutionWhatsappAdapter adapter = new EvolutionWhatsappAdapter(builder, buildProperties());

        server.expect(requestTo("http://whatsapp-gateway.internal:3001/api/groups/resolve-invite"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Api-Key", "wa-secret-key"))
                .andExpect(header("x-gateway-token", "wa-secret-key"))
                .andExpect(content().string(containsString("https://chat.whatsapp.com/AbCdEf1234567890")))
                .andRespond(withSuccess("""
                        {
                          "groupJid": "120363555444333@g.us",
                          "subject": "Taverna do Dragão",
                          "inviteCode": "AbCdEf1234567890",
                          "alreadyMember": false
                        }
                        """, MediaType.APPLICATION_JSON));

        var resolved = adapter.resolveGroupInvite("https://chat.whatsapp.com/AbCdEf1234567890");
        assertThat(resolved.groupJid()).isEqualTo("120363555444333@g.us");
        assertThat(resolved.subject()).isEqualTo("Taverna do Dragão");
        assertThat(resolved.inviteCode()).isEqualTo("AbCdEf1234567890");
        assertThat(resolved.alreadyMember()).isFalse();
        server.verify();

        // 409 WHATSAPP_NOT_READY -> WhatsappGatewayStateException
        server.reset();
        server.expect(requestTo("http://whatsapp-gateway.internal:3001/api/groups/resolve-invite"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.CONFLICT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"WHATSAPP_NOT_READY\",\"message\":\"Bot desconectado.\"}"));

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> adapter.resolveGroupInvite("https://chat.whatsapp.com/AbCdEf1234567890")
        )
                .isInstanceOf(br.com.criticando.domain.exception.WhatsappGatewayStateException.class)
                .hasMessageContaining("Bot desconectado");
        server.verify();

        // 400 INVALID_GROUP_INVITE -> DomainException
        server.reset();
        server.expect(requestTo("http://whatsapp-gateway.internal:3001/api/groups/resolve-invite"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"INVALID_GROUP_INVITE\",\"message\":\"Convite expirado.\"}"));

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> adapter.resolveGroupInvite("https://chat.whatsapp.com/ExpiredCode12345")
        )
                .isInstanceOf(br.com.criticando.domain.exception.DomainException.class)
                .hasMessageContaining("Convite expirado");
        server.verify();
    }
}
