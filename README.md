# Criticando

Sistema de conquistas, troféus e figurinhas de WhatsApp para mesas de RPG, com arquitetura 100% provisionada na Azure na região **`brazilsouth`** (compatível com políticas de assinatura restritas a `brazilsouth`, `canadacentral`, `italynorth`, `chilecentral` e `northcentralus`).

## Estrutura do Monorepo

- `api/openapi.yaml` — Contrato OpenAPI 3.1 (Source of Truth entre backend e frontend).
- `infra/` — Infraestrutura como código (Terraform + OIDC): Resource Group, Storage Account (Blob Storage público, Azure File Share e **Static Website `$web`**), Cosmos DB NoSQL, Azure Container Apps (API + Gateway WhatsApp com auto-sleep após 3h) e RBAC com Managed Identity.
- `backend/` — API Java 21 + Spring Boot 3 (Arquitetura Hexagonal, validação JWT Google OAuth, conversão para figurinha WebP, Cosmos DB, Blob Storage e controle de ciclo de vida do gateway).
- `whatsapp-gateway/` — Microsserviço Node.js (Baileys) com persistência de sessão em `/app/session` via Azure File Share e `min_replicas = 0` sob demanda.
- `frontend/` — SPA React + TypeScript + Vite (Painel do Narrador e Mural Público `/mural/:publicSlug` sem spoilers).

---

## Hospedagem do Frontend (Azure Storage Static Website em `brazilsouth`)

Em vez de Azure Static Web Apps (`Microsoft.Web/staticSites`, indisponível em `brazilsouth`), o bundle estático (`frontend/dist`) é hospedado no recurso **Static Website** (`$web`) da **Azure Storage Account** já existente em `brazilsouth`:

- **Documentos SPA configurados via Terraform (`azurerm_storage_account_static_website`):**
  - `index_document = "index.html"`
  - `error_404_document = "index.html"` (garante o fallback do React Router para rotas como `/login`, `/dashboard` e `/mural/:publicSlug`).
- **CORS e URL do Mural na API:** configurados automaticamente pelo Terraform usando `trimsuffix(azurerm_storage_account.main.primary_web_endpoint, "/")`.
- **Deploy contínuo (`.github/workflows/frontend-deploy.yml`):** gera tipos OpenAPI (`npm run generate:api`), compila com Vite (`npm run build`), autentica na Azure via OIDC (`azure/login@v2`) e publica `frontend/dist` no container `$web` com `az storage blob upload-batch --overwrite` (com `Cache-Control: no-cache, no-store, must-revalidate` em `index.html`).

---

## Checklist de Deploy e Configuração

### 1. GitHub Secrets obrigatórios
- Autenticação Azure (OIDC — sem Client Secret estático):
  - `AZURE_CLIENT_ID`
  - `AZURE_TENANT_ID`
  - `AZURE_SUBSCRIPTION_ID`
- Estado remoto Terraform e recursos únicos:
  - `TF_STATE_RG`
  - `TF_STATE_SA`
  - `STORAGE_ACCOUNT_NAME`
  - `COSMOSDB_ACCOUNT_NAME`
- Segredos da aplicação:
  - `GOOGLE_CLIENT_ID`
  - `WHATSAPP_API_KEY` (mínimo 16 caracteres)
  - `WEBHOOK_API_KEY` (mínimo 16 caracteres)

### 2. GitHub Variables obrigatórias
- Infraestrutura base e Terraform state:
  - `AZURE_LOCATION` (`brazilsouth`)
  - `RESOURCE_GROUP_NAME`
  - `BLOB_CONTAINER_NAME`
  - `FILE_SHARE_NAME`
  - `FILE_SHARE_QUOTA_GB`
  - `COSMOSDB_FREE_TIER_ENABLED`
  - `TF_STATE_CONTAINER`
  - `TF_STATE_KEY`
  - `TF_STATE_USE_AZUREAD` (opcional, padrão `false`)
- Compute e Frontend:
  - `CONTAINER_APP_ENVIRONMENT_NAME`
  - `API_CONTAINER_APP_NAME`
  - `WHATSAPP_CONTAINER_APP_NAME`
  - `VITE_API_BASE_URL` (URL pública HTTPS retornada pelo output `api_url` do Terraform)
- Opcionais:
  - `WHATSAPP_AUTO_SLEEP_IDLE_HOURS` (padrão `3`)
  - `WHATSAPP_LOG_LEVEL` (padrão `info`)
  - `EXTRA_CORS_ALLOWED_ORIGINS` (ex.: `http://localhost:5173` para testes locais contra a API)
  - `API_CONTAINER_IMAGE` / `WHATSAPP_CONTAINER_IMAGE` (padrão `ghcr.io/<owner-lowercase>/criticando-backend:latest` e `criticando-whatsapp-gateway:latest`)

### 3. Ordem recomendada dos pipelines (`.github/workflows/`)
1. **Publicar imagens iniciais (ou rodar `backend-deploy.yml` e `whatsapp-gateway-deploy.yml`):** garante que as imagens existam no GHCR.
2. **`infra-deploy.yml` (`infra/**`):** executa `terraform plan/apply`, habilita o Static Website (`$web`), provisiona os Container Apps + RBAC e exibe os outputs `api_url` e `frontend_url`.
3. **Atualizar `VITE_API_BASE_URL`** nas GitHub Variables com o valor de `api_url`.
4. **Configurar Origens JavaScript autorizadas no Google OAuth** (ver seção abaixo).
5. **`frontend-deploy.yml` (`frontend/**`):** compila o Vite e envia `frontend/dist` para `$web`.

### 4. Google OAuth 2.0 — Origens JavaScript autorizadas
No **Google Cloud Console** → *APIs e Serviços* → *Credenciais* → seu *ID do cliente OAuth 2.0 (Aplicativo da Web)*, adicione em **Origens JavaScript autorizadas** (*Authorized JavaScript origins*):

- **Produção (Azure Storage Static Website em `brazilsouth`):**
  - Copie exatamente o valor do output `frontend_url` do Terraform (**sem barra `/` no final**), no formato:
    ```text
    https://<STORAGE_ACCOUNT_NAME>.z<zona>.web.core.windows.net
    ```
    *(Exemplo de formato: `https://stcriticandoprod.z15.web.core.windows.net` — você também pode consultar em Azure Portal → Storage Account → Data management → Static website → Primary endpoint, removendo a `/` final).*
- **Desenvolvimento local (opcional):**
  - `http://localhost:5173`