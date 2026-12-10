<div align="center">
  <img src="frontend/public/mascot-d20.png" alt="Mascote Mímico D20 do Criticando" width="120" />
  <h1>Criticando</h1>
  <p><strong>Conquistas, figurinhas de WhatsApp e mural público de troféus para mesas de RPG — na hora da cena.</strong></p>

  <p>
    <img src="https://img.shields.io/badge/Java-21-ED8B00?style=flat-square&logo=openjdk&logoColor=white" alt="Java 21" />
    <img src="https://img.shields.io/badge/Spring_Boot-3.4-6DB33F?style=flat-square&logo=springboot&logoColor=white" alt="Spring Boot 3.4" />
    <img src="https://img.shields.io/badge/React-18_+_TypeScript-61DAFB?style=flat-square&logo=react&logoColor=111111" alt="React 18 + TypeScript" />
    <img src="https://img.shields.io/badge/WhatsApp_Gateway-Node_20_+_Baileys-25D366?style=flat-square&logo=whatsapp&logoColor=white" alt="Node 20 + Baileys" />
    <img src="https://img.shields.io/badge/API--First-OpenAPI_3.1-85EA2D?style=flat-square&logo=openapiinitiative&logoColor=111111" alt="OpenAPI 3.1" />
    <img src="https://img.shields.io/badge/Infra-Terraform_+_Azure-7B42BC?style=flat-square&logo=terraform&logoColor=white" alt="Terraform + Azure" />
  </p>
</div>

Em mesas de RPG, as melhores histórias acontecem no improviso — uma falha crítica absurda, uma rolagem que salva o grupo com 1 HP ou um plano sem pé nem cabeça que funciona. O **Criticando** resolve dois problemas comuns entre narradores e jogadores:

1. **Premiação instantânea sem quebrar o ritmo da sessão:** o narrador escolhe uma conquista no portal, digita apenas o nome do jogador na cena e dispara na mesma hora uma **figurinha WebP (`512×512`) + anúncio formatado** direto no grupo do WhatsApp da campanha.
2. **Memória da campanha sem spoilers:** cada mesa ganha um **Mural Público** próprio (`/mural/:publicSlug`), acessível sem login pelos jogadores, exibindo apenas os troféus já conquistados e mantendo conquistas não desbloqueadas ocultas.

<p align="center">
  <img src="docs/screenshots/dashboard.png" alt="Portal do Narrador — Dashboard do Criticando" width="100%" />
</p>

---

## Como funciona na prática (Fluxo de uso)

1. **Autenticação do Narrador (`/login`):**
   - Apenas o narrador entra usando **Google OAuth 2.0**. Os jogadores não precisam de conta nem cadastro para receber troféus ou acessar o mural público.
2. **Criação e configuração de campanhas (`/dashboard`):**
   - Clique em **+ Nova campanha**, informe o nome da mesa e cole o **link ou código de convite** do grupo do WhatsApp (ou o JID `@g.us`). O backend resolve o convite via gateway e persiste exclusivamente o `groupJid` (`...@g.us`).
   - Pelo rodapé da campanha em **Configurações da campanha**, é possível editar o nome/destino da mesa, copiar o link do mural ou excluir a campanha (com confirmação explícita em dois passos).
3. **Conexão com o WhatsApp (Sob demanda):**
   - O indicador na barra superior mostra o estado real do gateway (`SLEEPING`, `STARTING`, `QR_PENDING` ou `READY`).
   - Quando estiver adormecido (`min_replicas = 0`), o backend acorda o container automaticamente ou via botão manual. Se a sessão precisar de pareamento, o QR Code é exibido no próprio portal para leitura no WhatsApp.
4. **Catálogo de conquistas (`Padrão` e `Da Campanha`):**
   - O catálogo já vem populado com **8 conquistas padrão** ilustradas (*Falha Crítica em 4K*, *Sobrevivente de 1 HP*, *Plano Duvidoso, Execução Perfeita*, *Imã de Encrenca*, *Diplomacia Improvável*, *Especialista em Distrações*, *Virada de Chave* e *Matador de Gigantes*).
   - Clique em **+ Criar conquista** para subir uma imagem PNG/JPG/WebP própria da mesa — convertida automaticamente em sticker WebP `512×512`.
   - Pelo menu **`...`** no canto superior esquerdo de qualquer card, você pode **Editar** (título, descrição e imagem opcional) ou **Excluir** da visualização. Editar uma conquista padrão gera uma personalização isolada apenas para aquela campanha, preservando o catálogo global das demais mesas.
5. **Disparo rápido na hora da cena:**
   - Clique no card da conquista desejada (indicador circular em terracota à direita), preencha o **Nome do jogador na cena** (com *autocomplete* dos nomes já premiados) e clique em **Enviar Figurinha + Mensagem**.
   - O sistema impede premiar o mesmo jogador com a mesma conquista duas vezes na mesma campanha (`409 Conflict`).
6. **Mural Público e comando `!mural` no grupo:**
   - Compartilhe o link de **Mural público** (`/mural/:publicSlug`) para os jogadores filtrarem troféus por personagem sem login.
   - No grupo do WhatsApp vinculado à campanha, qualquer participante pode enviar **`!mural`** para receber o resumo dos últimos troféus e o link direto do mural.

---

## Arquitetura e destaques técnicos

```text
criticando/
├── api/openapi.yaml            # Contrato OpenAPI 3.1 (Source of Truth entre backend e frontend)
├── backend/                    # API REST Java 21 + Spring Boot 3.4 (Arquitetura Hexagonal)
├── frontend/                   # SPA React 18 + TypeScript + Vite + Tailwind CSS
├── whatsapp-gateway/           # Microsserviço Node.js 20 + Express + Baileys + Sharp
├── infra/                      # Terraform (Azure Container Apps, Cosmos DB, Storage, RBAC)
└── .github/workflows/ci-cd.yml # Pipeline único (infra -> backend / whatsapp -> frontend)
```

### Escolhas arquiteturais relevantes

- **API-First com OpenAPI 3.1 (`api/openapi.yaml`):**
  - O contrato centraliza rotas, payloads, validações e esquemas de segurança (`googleBearerAuth` em `/api/admin/**`, `webhookApiKeyAuth` via `X-Webhook-Key` em `/api/webhooks/whatsapp` e acesso aberto em `/api/public/mural/{publicSlug}`).
  - No **backend**, o `openapi-generator-maven-plugin` gera interfaces `*Api` e DTOs durante `generate-sources`.
  - No **frontend**, `npm run generate:api` (`openapi-typescript`) gera [`frontend/src/api/schema.d.ts`](frontend/src/api/schema.d.ts), mantendo os tipos HTTP sincronizados ponta a ponta.
- **Arquitetura Hexagonal (Ports & Adapters) no Backend:**
  - `domain`: entidades (`Campaign`, `Achievement`, `Trophy`) e Value Objects (`PlayerName`, `CampaignSlug`) em Java puro, protegidos por testes de arquitetura ArchUnit (`HexagonalArchitectureAndOpenApiContractTest`).
  - `application`: casos de uso e portas (`in` / `out`) isolando regras como anti-duplicidade (`Trophy.award`), resolução de convite e comandos (`WhatsappCommandStrategy` com `MuralCommandStrategy`).
  - `infrastructure`: adaptadores de entrada REST/Webhook/Scheduler e de saída para Azure Cosmos DB, Azure Blob Storage, conversão WebP (`webp-imageio`), Gateway WhatsApp (com `AutoWakeWhatsappDecorator`) e Azure Resource Manager (`AzureContainerAppsLifecycleAdapter`).
- **Isolamento por campanha e modelo de dados (Cosmos DB NoSQL):**
  - Containers particionados: `campaigns` (`/narratorEmail`), `achievements` (`/scope`: `"GLOBAL"` ou `"campaign:<id>"`) e `trophy_history` (`/campaignId`).
  - Personalizações de conquistas padrão são salvas como overrides determinísticos (`<globalId>__override__<campaignId>`), evitando impacto em outras campanhas ou narradores.
  - Troféus usam ID determinístico `${campaignId}_${playerNormalizedKey}_${achievementId}` com normalização sem acentos (`PlayerName`), garantindo bloqueio atômico contra duplicidade.
- **Gateway WhatsApp desacoplado e scale-to-zero (`whatsapp-gateway/`):**
  - Serviço Node.js 20 com Baileys e Sharp expondo `/health`, `/qr`, `/groups/resolve`, `/send-sticker` e `/send-text`, protegido por token (`X-Api-Key`).
  - Sessão do WhatsApp sincronizada automaticamente com Azure Blob Storage (`whatsapp-session`) para sobreviver a reinícios e escalonamento `min_replicas = 0` após período de inatividade (`WhatsappAutoSleepScheduler`).
- **Frontend SPA em Azure Storage Static Website (`$web`):**
  - Build Vite publicado no container `$web` com `index_document` e `error_404_document` apontando para `index.html`, habilitando roteamento React Router (`/login`, `/dashboard`, `/admin`, `/mural/:publicSlug`) sem depender de Azure Static Web Apps.

---

## Infraestrutura por conta própria (Self-Hosted)

> [!IMPORTANT]
> **Este projeto não disponibiliza ambiente público nem infraestrutura hospedada pronta para uso de terceiros.**  
> O Criticando foi projetado para uso **self-hosted**: quem desejar executá-lo em produção precisa provisionar, custear e gerenciar sua própria infraestrutura, credenciais e pareamento de WhatsApp.

Para subir uma instância própria na Azure utilizando os arquivos de [`infra/`](infra/) e o workflow [`.github/workflows/ci-cd.yml`](.github/workflows/ci-cd.yml), você precisará gerenciar por conta própria:

1. **Recursos Cloud (provisionáveis via Terraform em `infra/`):**
   - **Azure Resource Group**, **Azure Cosmos DB (NoSQL API)** (`criticando-db` com containers `campaigns`, `achievements`, `trophy_history`).
   - **Azure Storage Account** com container Blob público (`achievements`), container Blob privado (`whatsapp-session`) e **Static Website (`$web`)**.
   - **Azure Container Apps Environment** + Log Analytics Workspace + dois Container Apps (`api` e `whatsapp_gateway`) com **Managed Identities** e atribuições RBAC.
2. **Credenciais externas e segredos:**
   - **Google Cloud Console:** Client ID OAuth 2.0 (Aplicativo da Web) com as origens JavaScript autorizadas do seu domínio/local.
   - **Chaves compartilhadas:** `WHATSAPP_API_KEY` e `WEBHOOK_API_KEY` (mínimo 16 caracteres cada).
   - **GitHub OIDC + Backend remoto Terraform:** `AZURE_CLIENT_ID`, `AZURE_TENANT_ID`, `AZURE_SUBSCRIPTION_ID`, `TF_STATE_RG`, `TF_STATE_SA`, além dos nomes únicos (`STORAGE_ACCOUNT_NAME`, `COSMOSDB_ACCOUNT_NAME`) e variáveis de `infra/variables.tf`.
3. **Instância própria do WhatsApp:**
   - Um número/conta WhatsApp pareado via QR Code no `whatsapp-gateway`, presente nos grupos onde deseja resolver convites e enviar figurinhas.
4. **Ciclo de vida no pipeline (`.github/workflows/ci-cd.yml`):**
   - `push` na `main` ou `workflow_dispatch` executa `infra` -> `backend` & `whatsapp` -> `frontend`.
   - O workflow inclui o input opcional `destroy` (padrão `false`, restrito a `workflow_dispatch`) para desmontar ambientes de laboratório via `terraform destroy` de forma controlada.

---

## Como executar localmente

### Pré-requisitos

- **Java 21** (o projeto inclui Maven Wrapper `mvnw` / `mvnw.cmd`)
- **Node.js 20+** e **npm**
- **Client ID do Google OAuth 2.0** (para autenticar no `/login` em execução local; adicione `http://localhost:5173` em *Origens JavaScript autorizadas*)

### Principais variáveis de ambiente

#### 1. Backend (`backend/src/main/resources/application.yml`)

O perfil **`local`** já vem configurado com armazenamento e banco em memória (`COSMOS_ENABLED=false`, `STORAGE_ENABLED=false`, `AZURE_ARM_ENABLED=false`), permitindo rodar sem conexão com a Azure:

| Variável | Padrão no perfil `local` | Descrição |
| :--- | :--- | :--- |
| `GOOGLE_CLIENT_ID` | `local-google-client-id` | Client ID OAuth 2.0 para validar o JWT do Google em `/api/admin/**` (informe o seu para login real) |
| `WHATSAPP_GATEWAY_URL` | `http://localhost:3001` | URL base do `whatsapp-gateway` |
| `WHATSAPP_API_KEY` | `local-whatsapp-api-key` | Chave compartilhada enviada ao gateway (`X-Api-Key`) |
| `WEBHOOK_API_KEY` | `local-webhook-api-key` | Chave esperada em `/api/webhooks/whatsapp` (`X-Webhook-Key`) |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | Origens permitidas no CORS |
| `PUBLIC_MURAL_BASE_URL` | `http://localhost:5173` | Base usada no link retornado pelo comando `!mural` |

#### 2. Gateway WhatsApp (`whatsapp-gateway/src/config.js`)

| Variável | Obrigatória | Descrição |
| :--- | :--- | :--- |
| `PORT` | Não (`3001`) | Porta HTTP do gateway |
| `WHATSAPP_API_KEY` | Sim | Mesma chave configurada no backend |
| `BACKEND_WEBHOOK_URL` | Sim | Ex.: `http://localhost:8080/api/webhooks/whatsapp` |
| `WEBHOOK_API_KEY` | Sim | Mesma chave configurada no backend (`X-Webhook-Key`) |
| `SESSION_DIR` | Não (`/app/session`) | Diretório local para arquivos de sessão (ex.: `./session` localmente) |
| `STORAGE_BLOB_ENDPOINT` / `STORAGE_CONNECTION_STRING` | Não | Opcionais em dev local; quando definidos, habilitam sync da sessão no Blob Storage |

#### 3. Frontend (`frontend/.env.example`)

Crie `frontend/.env.local` com:

```env
VITE_API_BASE_URL=http://localhost:8080
VITE_GOOGLE_CLIENT_ID=seu-google-client-id.apps.googleusercontent.com
```

### Subindo e testando cada módulo

**Backend (Java 21 + Spring Boot):**
```bash
cd backend

# Rodar suíte completa de testes (JUnit 5, Spring MockMvc e ArchUnit)
./mvnw -B clean test        # Windows PowerShell: .\mvnw.cmd -B clean test

# Subir API localmente com repositórios e storage em memória
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
# Windows PowerShell: .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
```

**Gateway WhatsApp (Node.js 20):**
```bash
cd whatsapp-gateway
npm install

# Checagem de sintaxe e testes unitários
npm run check && npm test

# Iniciar gateway (configure WHATSAPP_API_KEY, BACKEND_WEBHOOK_URL e WEBHOOK_API_KEY)
npm start
```

**Frontend (React + Vite):**
```bash
cd frontend
npm install

# Regenerar tipos TypeScript sempre que api/openapi.yaml for alterado
npm run generate:api

# Servidor de desenvolvimento (http://localhost:5173)
npm run dev

# Build de produção + checagem TypeScript (tsc -b && vite build)
npm run build
```

---

### Espaços reservados para os prints finais pós-deploy

Após concluir o deploy final na sua infraestrutura, salve as capturas nos caminhos abaixo em `docs/screenshots/` para ativar o restante da galeria:

| Tela / Fluxo | Arquivo esperado | Markdown pronto para usar no README |
| :--- | :--- | :--- |
| **Mural Público (`/mural/:publicSlug`)** | `docs/screenshots/mural-publico.png` | `![Mural Público de Troféus](docs/screenshots/mural-publico.png)` |
| **Pareamento do WhatsApp (QR Code no portal)** | `docs/screenshots/whatsapp-pareamento-qr.png` | `![Pareamento WhatsApp via QR Code](docs/screenshots/whatsapp-pareamento-qr.png)` |
| **Entrega no WhatsApp (Figurinha + `!mural`)** | `docs/screenshots/whatsapp-figurinha-grupo.png` | `![Figurinha e comando !mural no WhatsApp](docs/screenshots/whatsapp-figurinha-grupo.png)` |