package br.com.criticando.architecture;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class HexagonalArchitectureAndOpenApiContractTest {

    private static final List<String> FORBIDDEN_CORE_REFERENCES = List.of(
            "org.springframework.",
            "com.azure.",
            "jakarta.",
            "javax.persistence.",
            "io.swagger.",
            "org.openapitools.",
            "br.com.criticando.infrastructure."
    );

    private static final List<String> FORBIDDEN_ANNOTATIONS = List.of(
            "@Service",
            "@Component",
            "@Repository",
            "@Controller",
            "@RestController",
            "@Autowired",
            "@Transactional"
    );

    @Test
    @DisplayName("Camadas domain e application devem ser 100% Java puro sem depender de Spring, Azure ou DTOs OpenAPI")
    void domainAndApplicationLayersMustBePureJavaWithoutFrameworkDependencies() throws IOException {
        Path mainJava = Path.of("src", "main", "java", "br", "com", "criticando");
        List<Path> coreDirectories = List.of(
                mainJava.resolve("domain"),
                mainJava.resolve("application")
        );

        List<String> violations = new ArrayList<>();
        int scannedFiles = 0;

        for (Path dir : coreDirectories) {
            assertThat(dir).exists();
            try (Stream<Path> walk = Files.walk(dir)) {
                List<Path> javaFiles = walk.filter(p -> p.toString().endsWith(".java")).toList();
                scannedFiles += javaFiles.size();

                for (Path file : javaFiles) {
                    String content = Files.readString(file);
                    for (String forbidden : FORBIDDEN_CORE_REFERENCES) {
                        if (content.contains(forbidden)) {
                            violations.add(file + " referencia pacote proibido: " + forbidden);
                        }
                    }
                    for (String annotation : FORBIDDEN_ANNOTATIONS) {
                        if (content.contains(annotation)) {
                            violations.add(file + " utiliza anotação de framework proibida: " + annotation);
                        }
                    }
                }
            }
        }

        assertThat(scannedFiles).isGreaterThanOrEqualTo(25);
        assertThat(violations).isEmpty();
    }

    @Test
    @DisplayName("Build Maven deve gerar todas as interfaces *Api, DTOs e anotações de segurança do contrato OpenAPI")
    void openApiGeneratorShouldProduceAllExpectedInterfacesDtosAndSecurityMetadata() throws Exception {
        List<String> expectedInterfaces = List.of(
                "br.com.criticando.infrastructure.adapter.in.web.api.WhatsappLifecycleApi",
                "br.com.criticando.infrastructure.adapter.in.web.api.CampaignsApi",
                "br.com.criticando.infrastructure.adapter.in.web.api.AchievementsApi",
                "br.com.criticando.infrastructure.adapter.in.web.api.TrophiesApi",
                "br.com.criticando.infrastructure.adapter.in.web.api.PublicMuralApi",
                "br.com.criticando.infrastructure.adapter.in.web.api.WebhooksApi"
        );

        for (String fqcn : expectedInterfaces) {
            Class<?> apiClass = Class.forName(fqcn);
            assertThat(apiClass).isInterface();
        }

        List<String> expectedDtos = List.of(
                "br.com.criticando.infrastructure.adapter.in.web.dto.WhatsappGatewayStatus",
                "br.com.criticando.infrastructure.adapter.in.web.dto.WhatsappStatusResponse",
                "br.com.criticando.infrastructure.adapter.in.web.dto.WhatsappQrResponse",
                "br.com.criticando.infrastructure.adapter.in.web.dto.ResolveWhatsappGroupInviteRequest",
                "br.com.criticando.infrastructure.adapter.in.web.dto.ResolveWhatsappGroupInviteResponse",
                "br.com.criticando.infrastructure.adapter.in.web.dto.CreateCampaignRequest",
                "br.com.criticando.infrastructure.adapter.in.web.dto.UpdateCampaignRequest",
                "br.com.criticando.infrastructure.adapter.in.web.dto.CampaignResponse",
                "br.com.criticando.infrastructure.adapter.in.web.dto.AchievementResponse",
                "br.com.criticando.infrastructure.adapter.in.web.dto.AwardTrophyRequest",
                "br.com.criticando.infrastructure.adapter.in.web.dto.TrophyResponse",
                "br.com.criticando.infrastructure.adapter.in.web.dto.PublicMuralResponse",
                "br.com.criticando.infrastructure.adapter.in.web.dto.WhatsappWebhookRequest",
                "br.com.criticando.infrastructure.adapter.in.web.dto.WhatsappWebhookResponse",
                "br.com.criticando.infrastructure.adapter.in.web.dto.ErrorResponse"
        );

        for (String fqcn : expectedDtos) {
            assertThat(Class.forName(fqcn)).isNotNull();
        }

        assertOperationSecurity(
                Class.forName("br.com.criticando.infrastructure.adapter.in.web.api.WhatsappLifecycleApi"),
                "getWhatsappPairingQr",
                List.of("googleBearerAuth")
        );
        assertOperationSecurity(
                Class.forName("br.com.criticando.infrastructure.adapter.in.web.api.WhatsappLifecycleApi"),
                "resolveWhatsappGroupInvite",
                List.of("googleBearerAuth")
        );
        assertOperationSecurity(
                Class.forName("br.com.criticando.infrastructure.adapter.in.web.api.CampaignsApi"),
                "createCampaign",
                List.of("googleBearerAuth")
        );
        assertOperationSecurity(
                Class.forName("br.com.criticando.infrastructure.adapter.in.web.api.CampaignsApi"),
                "updateCampaign",
                List.of("googleBearerAuth")
        );
        assertOperationSecurity(
                Class.forName("br.com.criticando.infrastructure.adapter.in.web.api.CampaignsApi"),
                "deleteCampaign",
                List.of("googleBearerAuth")
        );
        assertOperationSecurity(
                Class.forName("br.com.criticando.infrastructure.adapter.in.web.api.AchievementsApi"),
                "updateCampaignAchievement",
                List.of("googleBearerAuth")
        );
        assertOperationSecurity(
                Class.forName("br.com.criticando.infrastructure.adapter.in.web.api.WebhooksApi"),
                "receiveWhatsappWebhook",
                List.of("webhookApiKeyAuth")
        );
        assertOperationSecurity(
                Class.forName("br.com.criticando.infrastructure.adapter.in.web.api.PublicMuralApi"),
                "getPublicMural",
                List.of()
        );
    }

    private static void assertOperationSecurity(
            Class<?> apiInterface,
            String methodName,
            List<String> expectedSecuritySchemeNames
    ) {
        Method method = Arrays.stream(apiInterface.getDeclaredMethods())
                .filter(m -> m.getName().equals(methodName))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Método não encontrado: " + methodName));

        Operation operation = method.getAnnotation(Operation.class);
        assertThat(operation).isNotNull();

        List<String> actualSchemes = Arrays.stream(operation.security())
                .map(SecurityRequirement::name)
                .filter(name -> !name.isBlank())
                .toList();

        assertThat(actualSchemes).containsExactlyElementsOf(expectedSecuritySchemeNames);
    }
}
