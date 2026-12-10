package br.com.criticando.infrastructure.adapter.in.web;

import br.com.criticando.application.port.out.WhatsappGatewayPort;
import br.com.criticando.infrastructure.adapter.in.web.api.AchievementsApi;
import br.com.criticando.infrastructure.adapter.in.web.api.CampaignsApi;
import br.com.criticando.infrastructure.adapter.in.web.api.PublicMuralApi;
import br.com.criticando.infrastructure.adapter.in.web.api.TrophiesApi;
import br.com.criticando.infrastructure.adapter.in.web.api.WebhooksApi;
import br.com.criticando.infrastructure.adapter.in.web.api.WhatsappLifecycleApi;
import br.com.criticando.infrastructure.adapter.in.webhook.WhatsappWebhookController;
import br.com.criticando.infrastructure.config.CriticandoProperties;
import br.com.criticando.infrastructure.config.SecurityConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "criticando.whatsapp.scheduler-enabled=false",
        "criticando.security.webhook-api-key=test-webhook-secret-999",
        "criticando.security.google-client-id=test-google-client-id.apps.googleusercontent.com"
})
@AutoConfigureMockMvc
@ActiveProfiles("local")
class SecurityAndControllersIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CriticandoProperties properties;

    @MockitoBean(name = "googleJwtDecoder")
    @Qualifier("googleJwtDecoder")
    private JwtDecoder jwtDecoder;

    @MockitoBean(name = "rawWhatsappGatewayAdapter")
    @Qualifier("rawWhatsappGatewayAdapter")
    private WhatsappGatewayPort rawWhatsappGatewayAdapter;

    @Test
    @DisplayName("Todos os @RestController devem implementar estritamente as interfaces *Api geradas do OpenAPI")
    void allRestControllersMustImplementGeneratedOpenApiInterfaces() {
        assertThat(CampaignsApi.class).isAssignableFrom(CampaignController.class);
        assertThat(AchievementsApi.class).isAssignableFrom(AchievementController.class);
        assertThat(TrophiesApi.class).isAssignableFrom(TrophyController.class);
        assertThat(PublicMuralApi.class).isAssignableFrom(PublicMuralController.class);
        assertThat(WhatsappLifecycleApi.class).isAssignableFrom(WhatsappLifecycleController.class);
        assertThat(WebhooksApi.class).isAssignableFrom(WhatsappWebhookController.class);
    }

    @Test
    @DisplayName("Validador Google OAuth2 deve exigir issuer oficial, audience GOOGLE_CLIENT_ID e e-mail verificado")
    void googleTokenValidatorShouldEnforceIssuerAudienceAndVerifiedEmail() {
        OAuth2TokenValidator<Jwt> validator = SecurityConfig.buildGoogleTokenValidator(properties);
        Instant now = Instant.now();

        Jwt validGoogleJwt = Jwt.withTokenValue("tok-valid")
                .header("alg", "RS256")
                .claim("iss", "https://accounts.google.com")
                .claim("aud", List.of("test-google-client-id.apps.googleusercontent.com"))
                .claim("email", "narrador@rpg.com")
                .claim("email_verified", true)
                .issuedAt(now.minusSeconds(30))
                .expiresAt(now.plusSeconds(600))
                .build();
        assertThat(validator.validate(validGoogleJwt).hasErrors()).isFalse();

        Jwt wrongAudienceJwt = Jwt.withTokenValue("tok-wrong-aud")
                .header("alg", "RS256")
                .claim("iss", "https://accounts.google.com")
                .claim("aud", List.of("other-client-id"))
                .claim("email", "narrador@rpg.com")
                .claim("email_verified", true)
                .issuedAt(now.minusSeconds(30))
                .expiresAt(now.plusSeconds(600))
                .build();
        assertThat(validator.validate(wrongAudienceJwt).hasErrors()).isTrue();

        Jwt wrongIssuerJwt = Jwt.withTokenValue("tok-wrong-iss")
                .header("alg", "RS256")
                .claim("iss", "https://evil.example.com")
                .claim("aud", List.of("test-google-client-id.apps.googleusercontent.com"))
                .claim("email", "narrador@rpg.com")
                .issuedAt(now.minusSeconds(30))
                .expiresAt(now.plusSeconds(600))
                .build();
        assertThat(validator.validate(wrongIssuerJwt).hasErrors()).isTrue();
    }

    @Test
    @DisplayName("Segurança e fluxo ponta a ponta: /api/admin/** (JWT), /api/public/** (anônimo) e /api/webhooks/whatsapp (API Key)")
    void shouldEnforceSecuritySchemesAndExecuteEndToEndFlow() throws Exception {
        // 1. /api/admin/** sem token -> 401 JSON ErrorResponse
        mockMvc.perform(get("/api/admin/campaigns"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        // 2. /api/webhooks/whatsapp sem ou com chave incorreta -> 401
        mockMvc.perform(post("/api/webhooks/whatsapp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"chatId\":\"120363999@g.us\",\"text\":\"!mural\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/webhooks/whatsapp")
                        .header("X-Webhook-Key", "wrong-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"chatId\":\"120363999@g.us\",\"text\":\"!mural\"}"))
                .andExpect(status().isUnauthorized());

        // 3. Wake, Status e QR Code do WhatsApp Gateway pelo narrador autenticado
        mockMvc.perform(get("/api/admin/whatsapp/qr"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        mockMvc.perform(post("/api/admin/whatsapp/wake")
                        .with(jwt().jwt(j -> j.claim("email", "narrador@rpg.com"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"));

        mockMvc.perform(get("/api/admin/whatsapp/status")
                        .with(jwt().jwt(j -> j.claim("email", "narrador@rpg.com"))))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.status").value("READY"));

        mockMvc.perform(get("/api/admin/whatsapp/qr")
                        .with(jwt().jwt(j -> j.claim("email", "narrador@rpg.com"))))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.connected").value(true))
                .andExpect(jsonPath("$.qrAvailable").value(false));

        // 4. Criar campanha
        MvcResult createCampaignResult = mockMvc.perform(post("/api/admin/campaigns")
                        .with(jwt().jwt(j -> j.claim("email", "narrador@rpg.com")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Crônicas de Baróvia",
                                  "whatsappTarget": "120363888777666@g.us"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.narratorEmail").value("narrador@rpg.com"))
                .andExpect(jsonPath("$.publicSlug").isNotEmpty())
                .andReturn();

        JsonNode createdCampaign = objectMapper.readTree(createCampaignResult.getResponse().getContentAsString());
        String campaignId = createdCampaign.get("id").asText();
        String publicSlug = createdCampaign.get("publicSlug").asText();

        // 5. Listar conquistas disponíveis (inclui as 8 conquistas GLOBAL do Figma semeadas pelo DefaultAchievementsSeeder)
        mockMvc.perform(get("/api/admin/campaigns/{campaignId}/achievements", campaignId)
                        .with(jwt().jwt(j -> j.claim("email", "narrador@rpg.com"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(8))
                .andExpect(jsonPath("$[0].id").value("global-falha-critica-4k"))
                .andExpect(jsonPath("$[0].title").value("Falha Crítica em 4K"))
                .andExpect(jsonPath("$[7].id").value("global-matador-de-gigantes"))
                .andExpect(jsonPath("$[7].title").value("Matador de Gigantes"));

        // 6. Criar conquista customizada via multipart/form-data (conversão real PNG -> WebP 512x512)
        MockMultipartFile imagePart = new MockMultipartFile(
                "image",
                "boss.png",
                MediaType.IMAGE_PNG_VALUE,
                generateSamplePngBytes()
        );

        MvcResult customAchResult = mockMvc.perform(multipart("/api/admin/campaigns/{campaignId}/achievements", campaignId)
                        .file(imagePart)
                        .param("title", "Caçador de Vampiros")
                        .param("description", "Derrotou o lorde sombrio no castelo.")
                        .with(jwt().jwt(j -> j.claim("email", "narrador@rpg.com"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.scope").value("campaign:" + campaignId))
                .andExpect(jsonPath("$.stickerWebpUrl").isNotEmpty())
                .andReturn();

        String customAchievementId = objectMapper.readTree(customAchResult.getResponse().getContentAsString())
                .get("id").asText();

        // 7. Outro narrador tentando acessar a campanha -> 403 Forbidden
        mockMvc.perform(get("/api/admin/campaigns/{campaignId}/achievements", campaignId)
                        .with(jwt().jwt(j -> j.claim("email", "intruso@rpg.com"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN_CAMPAIGN_ACCESS"));

        // 8. Disparar conquista para jogador "Aragorn" -> 201 Created + entrega dupla WhatsApp
        mockMvc.perform(post("/api/admin/campaigns/{campaignId}/trophies", campaignId)
                        .with(jwt().jwt(j -> j.claim("email", "narrador@rpg.com")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "achievementId": "%s",
                                  "playerName": "Aragorn"
                                }
                                """.formatted(customAchievementId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.playerDisplayName").value("Aragorn"))
                .andExpect(jsonPath("$.playerNormalizedKey").value("aragorn"));

        verify(rawWhatsappGatewayAdapter).sendSticker(eq("120363888777666@g.us"), contains(".webp"));
        verify(rawWhatsappGatewayAdapter).sendTextMessage(eq("120363888777666@g.us"), contains("Aragorn"));

        // 9. Tentar disparar a mesma conquista para "Árágòrn" (mesma chave normalizada) -> 409 Conflict
        mockMvc.perform(post("/api/admin/campaigns/{campaignId}/trophies", campaignId)
                        .with(jwt().jwt(j -> j.claim("email", "narrador@rpg.com")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "achievementId": "%s",
                                  "playerName": "Árágòrn"
                                }
                                """.formatted(customAchievementId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TROPHY_ALREADY_AWARDED"));

        // 10. Mural público anônimo (/api/public/mural/{publicSlug}) sem login -> 200 OK sem spoilers (apenas 1 troféu desbloqueado)
        mockMvc.perform(get("/api/public/mural/{publicSlug}", publicSlug))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.campaignName").value("Crônicas de Baróvia"))
                .andExpect(jsonPath("$.totalUnlocked").value(1))
                .andExpect(jsonPath("$.trophies.length()").value(1))
                .andExpect(jsonPath("$.trophies[0].achievementTitle").value("Caçador de Vampiros"));

        // 11. Webhook !mural com X-Webhook-Key (e também X-Webhook-Api-Key) -> 200 OK processado
        mockMvc.perform(post("/api/webhooks/whatsapp")
                        .header("X-Webhook-Key", "test-webhook-secret-999")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "event": "messages.upsert",
                                  "chatId": "120363888777666@g.us",
                                  "text": "!mural",
                                  "fromMe": false
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.processed").value(true))
                .andExpect(jsonPath("$.command").value("!mural"));

        mockMvc.perform(post("/api/webhooks/whatsapp")
                        .header("X-Webhook-Api-Key", "test-webhook-secret-999")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "chatId": "120363888777666@g.us",
                                  "text": "!mural",
                                  "fromMe": false
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.processed").value(true));

        // 12. Resolução de convite de grupo (/api/admin/whatsapp/groups/resolve-invite) protegida por JWT
        mockMvc.perform(post("/api/admin/whatsapp/groups/resolve-invite")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"invite\":\"https://chat.whatsapp.com/AbCdEf1234567890\"}"))
                .andExpect(status().isUnauthorized());

        org.mockito.Mockito.when(rawWhatsappGatewayAdapter.resolveGroupInvite("https://chat.whatsapp.com/AbCdEf1234567890"))
                .thenReturn(new br.com.criticando.domain.model.WhatsappGroupInviteResolution(
                        "120363555000111@g.us",
                        "Grupo da Mesa",
                        "AbCdEf1234567890",
                        false
                ));

        mockMvc.perform(post("/api/admin/whatsapp/groups/resolve-invite")
                        .with(jwt().jwt(j -> j.claim("email", "narrador@rpg.com")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"invite\":\"https://chat.whatsapp.com/AbCdEf1234567890\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupJid").value("120363555000111@g.us"))
                .andExpect(jsonPath("$.subject").value("Grupo da Mesa"))
                .andExpect(jsonPath("$.inviteCode").value("AbCdEf1234567890"))
                .andExpect(jsonPath("$.alreadyMember").value(false));

        // 13. Criação de campanha aceitando diretamente o link de convite e salvando o groupJid resolvido
        mockMvc.perform(post("/api/admin/campaigns")
                        .with(jwt().jwt(j -> j.claim("email", "narrador@rpg.com")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Campanha via Convite",
                                  "whatsappTarget": "https://chat.whatsapp.com/AbCdEf1234567890"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.whatsappTarget").value("120363555000111@g.us"));

        // 14. Erro de estado do gateway (WHATSAPP_NOT_READY) retorna 409 Conflict com código estruturado
        org.mockito.Mockito.when(rawWhatsappGatewayAdapter.resolveGroupInvite("https://chat.whatsapp.com/OfflineBotCode1234"))
                .thenThrow(new br.com.criticando.domain.exception.WhatsappGatewayStateException(
                        "WHATSAPP_NOT_READY",
                        "Sessão do WhatsApp ainda não está conectada."
                ));

        mockMvc.perform(post("/api/admin/whatsapp/groups/resolve-invite")
                        .with(jwt().jwt(j -> j.claim("email", "narrador@rpg.com")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"invite\":\"https://chat.whatsapp.com/OfflineBotCode1234\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WHATSAPP_NOT_READY"));

        // 15. Criação de campanha com convite que falha na resolução retorna 409 e NÃO persiste a URL
        mockMvc.perform(post("/api/admin/campaigns")
                        .with(jwt().jwt(j -> j.claim("email", "narrador@rpg.com")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Campanha Que Nao Deve Salvar Link",
                                  "whatsappTarget": "https://chat.whatsapp.com/OfflineBotCode1234"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WHATSAPP_NOT_READY"));

        mockMvc.perform(get("/api/admin/campaigns")
                        .with(jwt().jwt(j -> j.claim("email", "narrador@rpg.com"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        // 16. Editar campanha existente (atualiza nome e destino preservando publicSlug)
        mockMvc.perform(put("/api/admin/campaigns/{campaignId}", campaignId)
                        .with(jwt().jwt(j -> j.claim("email", "narrador@rpg.com")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Crônicas de Baróvia — Arco II",
                                  "whatsappTarget": "120363999111222@g.us"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(campaignId))
                .andExpect(jsonPath("$.name").value("Crônicas de Baróvia — Arco II"))
                .andExpect(jsonPath("$.publicSlug").value(publicSlug))
                .andExpect(jsonPath("$.whatsappTarget").value("120363999111222@g.us"));

        // 17. Editar conquista customizada (sem reenviar imagem) e personalizar conquista padrão GLOBAL
        mockMvc.perform(multipart(org.springframework.http.HttpMethod.PUT,
                        "/api/admin/campaigns/{campaignId}/achievements/{achievementId}", campaignId, customAchievementId)
                        .param("title", "Caçador de Vampiros Lendário")
                        .param("description", "Encerrou a maldição de Baróvia.")
                        .with(jwt().jwt(j -> j.claim("email", "narrador@rpg.com"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(customAchievementId))
                .andExpect(jsonPath("$.title").value("Caçador de Vampiros Lendário"));

        mockMvc.perform(multipart(org.springframework.http.HttpMethod.PUT,
                        "/api/admin/campaigns/{campaignId}/achievements/{achievementId}", campaignId, "global-falha-critica-4k")
                        .param("title", "Falha Crítica em 8K")
                        .param("description", "Até o escudo do mestre rachou.")
                        .with(jwt().jwt(j -> j.claim("email", "narrador@rpg.com"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("global-falha-critica-4k__override__" + campaignId))
                .andExpect(jsonPath("$.scope").value("campaign:" + campaignId))
                .andExpect(jsonPath("$.title").value("Falha Crítica em 8K"));

        // Catálogo continua com 9 itens (7 padrão restantes + 1 customizada + 1 override da padrão, sem duplicata)
        mockMvc.perform(get("/api/admin/campaigns/{campaignId}/achievements", campaignId)
                        .with(jwt().jwt(j -> j.claim("email", "narrador@rpg.com"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(9));

        // 18. Excluir campanha (outro narrador -> 403; dono -> 204; mural público -> 404)
        mockMvc.perform(delete("/api/admin/campaigns/{campaignId}", campaignId)
                        .with(jwt().jwt(j -> j.claim("email", "intruso@rpg.com"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/admin/campaigns/{campaignId}", campaignId)
                        .with(jwt().jwt(j -> j.claim("email", "narrador@rpg.com"))))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/admin/campaigns")
                        .with(jwt().jwt(j -> j.claim("email", "narrador@rpg.com"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        mockMvc.perform(get("/api/public/mural/{publicSlug}", publicSlug))
                .andExpect(status().isNotFound());
    }

    private static byte[] generateSamplePngBytes() throws Exception {
        BufferedImage img = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.MAGENTA);
        g.fillOval(16, 16, 224, 224);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }
}
