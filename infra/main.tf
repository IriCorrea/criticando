terraform {
  required_version = ">= 1.6.0"

  backend "azurerm" {
    use_oidc = true
  }

  required_providers {
    azurerm = {
      source  = "hashicorp/azurerm"
      version = "~> 4.0"
    }
  }
}

provider "azurerm" {
  features {}
  use_oidc = true
}

data "azurerm_client_config" "current" {}

resource "azurerm_resource_group" "main" {
  name     = var.resource_group_name
  location = var.location
}

resource "azurerm_storage_account" "main" {
  name                            = var.storage_account_name
  resource_group_name             = azurerm_resource_group.main.name
  location                        = azurerm_resource_group.main.location
  account_tier                    = "Standard"
  account_replication_type        = "LRS"
  allow_nested_items_to_be_public = true
  min_tls_version                 = "TLS1_2"
}

resource "azurerm_storage_container" "media" {
  name                  = var.blob_container_name
  storage_account_id    = azurerm_storage_account.main.id
  container_access_type = "blob"
}

resource "azurerm_storage_container" "whatsapp_session" {
  name                  = var.whatsapp_session_blob_container_name
  storage_account_id    = azurerm_storage_account.main.id
  container_access_type = "private"
}

resource "azurerm_storage_share" "whatsapp_session" {
  name               = var.file_share_name
  storage_account_id = azurerm_storage_account.main.id
  quota              = var.file_share_quota_gb
}

resource "azurerm_storage_account_static_website" "frontend" {
  storage_account_id = azurerm_storage_account.main.id
  index_document     = "index.html"
  error_404_document = "index.html"
}

resource "azurerm_cosmosdb_account" "main" {
  name                = var.cosmosdb_account_name
  location            = azurerm_resource_group.main.location
  resource_group_name = azurerm_resource_group.main.name
  offer_type          = "Standard"
  kind                = "GlobalDocumentDB"
  free_tier_enabled   = var.cosmosdb_free_tier_enabled

  consistency_policy {
    consistency_level = "Session"
  }

  geo_location {
    location          = azurerm_resource_group.main.location
    failover_priority = 0
    zone_redundant    = false
  }
}

resource "azurerm_cosmosdb_sql_database" "main" {
  name                = var.cosmosdb_database_name
  resource_group_name = azurerm_resource_group.main.name
  account_name        = azurerm_cosmosdb_account.main.name
  throughput          = var.cosmosdb_database_throughput
}

resource "azurerm_cosmosdb_sql_container" "containers" {
  for_each = var.cosmosdb_containers

  name                = each.key
  resource_group_name = azurerm_resource_group.main.name
  account_name        = azurerm_cosmosdb_account.main.name
  database_name       = azurerm_cosmosdb_sql_database.main.name
  partition_key_paths = [each.value]
}

# --- Fase 5: Compute (Azure Container Apps Consumption) & Frontend (Azure Storage Static Website) ---

locals {
  frontend_default_url = trimsuffix(azurerm_storage_account.main.primary_web_endpoint, "/")
  cors_allowed_origins = join(",", distinct(compact([
    for origin in concat([local.frontend_default_url], split(",", var.extra_cors_allowed_origins)) :
    trimsuffix(trimspace(origin), "/")
  ])))
  backend_webhook_url = "https://${var.api_container_app_name}.${azurerm_container_app_environment.main.default_domain}/api/webhooks/whatsapp"
}

resource "azurerm_log_analytics_workspace" "main" {
  name                = var.log_analytics_workspace_name
  location            = azurerm_resource_group.main.location
  resource_group_name = azurerm_resource_group.main.name
  sku                 = "PerGB2018"
  retention_in_days   = 30
}

resource "azurerm_container_app_environment" "main" {
  name                       = var.container_app_environment_name
  location                   = azurerm_resource_group.main.location
  resource_group_name        = azurerm_resource_group.main.name
  logs_destination           = "log-analytics"
  log_analytics_workspace_id = azurerm_log_analytics_workspace.main.id

  workload_profile {
    name                  = "Consumption"
    workload_profile_type = "Consumption"
  }
}

resource "azurerm_user_assigned_identity" "whatsapp_gateway" {
  name                = "id-${var.whatsapp_container_app_name}"
  location            = azurerm_resource_group.main.location
  resource_group_name = azurerm_resource_group.main.name
}

resource "azurerm_user_assigned_identity" "api" {
  name                = "id-${var.api_container_app_name}"
  location            = azurerm_resource_group.main.location
  resource_group_name = azurerm_resource_group.main.name
}

resource "azurerm_container_app" "whatsapp_gateway" {
  name                         = var.whatsapp_container_app_name
  container_app_environment_id = azurerm_container_app_environment.main.id
  resource_group_name          = azurerm_resource_group.main.name
  revision_mode                = "Single"

  identity {
    type         = "UserAssigned"
    identity_ids = [azurerm_user_assigned_identity.whatsapp_gateway.id]
  }

  secret {
    name  = "whatsapp-api-key"
    value = var.whatsapp_api_key
  }

  secret {
    name  = "webhook-api-key"
    value = var.webhook_api_key
  }

  # Azure Container Apps Express não suporta service discovery interno (.internal / http://<app-name>);
  # a comunicação app-to-app ocorre via HTTPS pelo FQDN do app. Todas as rotas sensíveis (/health, /qr, /qr.png, /api/messages/*)
  # exigem autenticação via WHATSAPP_API_KEY / WHATSAPP_GATEWAY_TOKEN.
  ingress {
    external_enabled = true
    target_port      = 3001
    transport        = "http"

    traffic_weight {
      latest_revision = true
      percentage      = 100
    }
  }

  template {
    min_replicas = 0
    max_replicas = 1

    container {
      name   = "whatsapp-gateway"
      image  = var.whatsapp_container_image
      cpu    = 0.25
      memory = "0.5Gi"

      env {
        name  = "NODE_ENV"
        value = "production"
      }

      env {
        name  = "PORT"
        value = "3001"
      }

      env {
        name  = "SESSION_DIR"
        value = "/app/session"
      }

      env {
        name  = "AZURE_CLIENT_ID"
        value = azurerm_user_assigned_identity.whatsapp_gateway.client_id
      }

      env {
        name  = "STORAGE_BLOB_ENDPOINT"
        value = azurerm_storage_account.main.primary_blob_endpoint
      }

      env {
        name  = "WHATSAPP_SESSION_BLOB_CONTAINER_NAME"
        value = azurerm_storage_container.whatsapp_session.name
      }

      env {
        name  = "LOG_LEVEL"
        value = var.whatsapp_log_level
      }

      env {
        name  = "BACKEND_WEBHOOK_URL"
        value = local.backend_webhook_url
      }

      env {
        name        = "WHATSAPP_API_KEY"
        secret_name = "whatsapp-api-key"
      }

      env {
        name        = "WEBHOOK_API_KEY"
        secret_name = "webhook-api-key"
      }

      liveness_probe {
        transport               = "HTTP"
        path                    = "/livez"
        port                    = 3001
        initial_delay           = 15
        interval_seconds        = 30
        timeout                 = 5
        failure_count_threshold = 3
      }
    }
  }

  lifecycle {
    # min_replicas é gerenciado dinamicamente pelo Auto-Wake / Auto-Sleep (3h) do backend;
    # image é atualizada pelo job whatsapp do pipeline ci-cd.yml a cada release.
    ignore_changes = [
      template[0].min_replicas,
      template[0].container[0].image,
    ]
  }
}

resource "azurerm_container_app" "api" {
  name                         = var.api_container_app_name
  container_app_environment_id = azurerm_container_app_environment.main.id
  resource_group_name          = azurerm_resource_group.main.name
  revision_mode                = "Single"

  identity {
    type         = "UserAssigned"
    identity_ids = [azurerm_user_assigned_identity.api.id]
  }

  secret {
    name  = "whatsapp-api-key"
    value = var.whatsapp_api_key
  }

  secret {
    name  = "webhook-api-key"
    value = var.webhook_api_key
  }

  ingress {
    external_enabled = true
    target_port      = 8080
    transport        = "http"

    traffic_weight {
      latest_revision = true
      percentage      = 100
    }
  }

  template {
    min_replicas = 0
    max_replicas = 2

    container {
      name   = "criticando-api"
      image  = var.api_container_image
      cpu    = 0.5
      memory = "1Gi"

      env {
        name  = "PORT"
        value = "8080"
      }

      env {
        name  = "AZURE_CLIENT_ID"
        value = azurerm_user_assigned_identity.api.client_id
      }

      env {
        name  = "GOOGLE_CLIENT_ID"
        value = var.google_client_id
      }

      env {
        name  = "CORS_ALLOWED_ORIGINS"
        value = local.cors_allowed_origins
      }

      env {
        name  = "PUBLIC_MURAL_BASE_URL"
        value = local.frontend_default_url
      }

      env {
        name  = "COSMOS_ENABLED"
        value = "true"
      }

      env {
        name  = "COSMOS_ENDPOINT"
        value = azurerm_cosmosdb_account.main.endpoint
      }

      env {
        name  = "COSMOS_DATABASE"
        value = azurerm_cosmosdb_sql_database.main.name
      }

      env {
        name  = "COSMOS_CAMPAIGNS_CONTAINER"
        value = "campaigns"
      }

      env {
        name  = "COSMOS_ACHIEVEMENTS_CONTAINER"
        value = "achievements"
      }

      env {
        name  = "COSMOS_TROPHIES_CONTAINER"
        value = "trophy_history"
      }

      env {
        name  = "STORAGE_ENABLED"
        value = "true"
      }

      env {
        name  = "STORAGE_BLOB_ENDPOINT"
        value = azurerm_storage_account.main.primary_blob_endpoint
      }

      env {
        name  = "BLOB_CONTAINER_NAME"
        value = azurerm_storage_container.media.name
      }

      env {
        name  = "WHATSAPP_GATEWAY_URL"
        value = "https://${azurerm_container_app.whatsapp_gateway.ingress[0].fqdn}"
      }

      env {
        name        = "WHATSAPP_API_KEY"
        secret_name = "whatsapp-api-key"
      }

      env {
        name        = "WEBHOOK_API_KEY"
        secret_name = "webhook-api-key"
      }

      env {
        name  = "WHATSAPP_AUTO_SLEEP_IDLE_HOURS"
        value = tostring(var.whatsapp_auto_sleep_idle_hours)
      }

      env {
        name  = "WHATSAPP_SCHEDULER_ENABLED"
        value = "true"
      }

      env {
        name  = "AZURE_ARM_ENABLED"
        value = "true"
      }

      env {
        name  = "AZURE_SUBSCRIPTION_ID"
        value = data.azurerm_client_config.current.subscription_id
      }

      env {
        name  = "RESOURCE_GROUP_NAME"
        value = azurerm_resource_group.main.name
      }

      env {
        name  = "WHATSAPP_CONTAINER_APP_NAME"
        value = azurerm_container_app.whatsapp_gateway.name
      }

      env {
        name  = "DEFAULT_ACHIEVEMENTS_SEEDER_ENABLED"
        value = "true"
      }
    }
  }

  lifecycle {
    # image é atualizada pelo job backend do pipeline ci-cd.yml a cada release.
    ignore_changes = [
      template[0].container[0].image,
    ]
  }
}

# Permissão RBAC restrita ao escopo exclusivo do Container App do WhatsApp para o backend alternar min_replicas (0 <-> 1)
resource "azurerm_role_assignment" "api_whatsapp_lifecycle" {
  scope                = azurerm_container_app.whatsapp_gateway.id
  role_definition_name = "Contributor"
  principal_id         = azurerm_user_assigned_identity.api.principal_id
}

# Permissão RBAC sem segredos estáticos para a Managed Identity do backend gravar/ler imagens e stickers no Blob Storage
resource "azurerm_role_assignment" "api_blob_data_contributor" {
  scope                = azurerm_storage_container.media.id
  role_definition_name = "Storage Blob Data Contributor"
  principal_id         = azurerm_user_assigned_identity.api.principal_id
}

# Permissão RBAC sem segredos estáticos para a Managed Identity do gateway WhatsApp persistir/ler a sessão no Blob Storage privado
resource "azurerm_role_assignment" "whatsapp_session_blob_data_contributor" {
  scope                = azurerm_storage_container.whatsapp_session.id
  role_definition_name = "Storage Blob Data Contributor"
  principal_id         = azurerm_user_assigned_identity.whatsapp_gateway.principal_id
}

# Permissão RBAC de plano de dados do Cosmos DB NoSQL (Cosmos DB Built-in Data Contributor) via Managed Identity
resource "azurerm_cosmosdb_sql_role_assignment" "api_cosmos_data_contributor" {
  resource_group_name = azurerm_resource_group.main.name
  account_name        = azurerm_cosmosdb_account.main.name
  role_definition_id  = "${azurerm_cosmosdb_account.main.id}/sqlRoleDefinitions/00000000-0000-0000-0000-000000000002"
  principal_id        = azurerm_user_assigned_identity.api.principal_id
  scope               = azurerm_cosmosdb_account.main.id
}
