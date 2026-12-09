variable "location" {
  description = "Região da Azure onde os recursos serão provisionados (ex: via TF_VAR_location)."
  type        = string

  validation {
    condition     = length(trimspace(var.location)) > 0
    error_message = "A região da Azure (location) não pode ser vazia."
  }
}

variable "resource_group_name" {
  description = "Nome do Resource Group principal da aplicação."
  type        = string

  validation {
    condition     = length(trimspace(var.resource_group_name)) > 0
    error_message = "O nome do Resource Group (resource_group_name) não pode ser vazio."
  }
}

variable "storage_account_name" {
  description = "Nome globalmente único da Storage Account para mídias (Blob) e sessão do WhatsApp (File Share)."
  type        = string

  validation {
    condition     = can(regex("^[a-z0-9]{3,24}$", var.storage_account_name))
    error_message = "O storage_account_name deve conter apenas letras minúsculas e números (3 a 24 caracteres)."
  }
}

variable "blob_container_name" {
  description = "Nome do container Blob com leitura pública para imagens originais e stickers WebP."
  type        = string

  validation {
    condition     = can(regex("^[a-z0-9](?:[a-z0-9-]{1,61}[a-z0-9])?$", var.blob_container_name))
    error_message = "O blob_container_name deve seguir as regras de nomenclatura do Azure Blob Storage (3 a 63 caracteres, minúsculas, números e hífens)."
  }
}

variable "whatsapp_session_blob_container_name" {
  description = "Nome do container Blob privado na Storage Account para persistência da sessão do gateway WhatsApp."
  type        = string
  default     = "whatsapp-session"

  validation {
    condition     = can(regex("^[a-z0-9](?:[a-z0-9-]{1,61}[a-z0-9])?$", var.whatsapp_session_blob_container_name))
    error_message = "O whatsapp_session_blob_container_name deve seguir as regras de nomenclatura do Azure Blob Storage (3 a 63 caracteres, minúsculas, números e hífens)."
  }
}

variable "file_share_name" {
  description = "Nome do Azure File Share para persistência da sessão do gateway do WhatsApp."
  type        = string

  validation {
    condition     = can(regex("^[a-z0-9](?:[a-z0-9-]{1,61}[a-z0-9])?$", var.file_share_name))
    error_message = "O file_share_name deve seguir as regras de nomenclatura do Azure Files (3 a 63 caracteres, minúsculas, números e hífens)."
  }
}

variable "file_share_quota_gb" {
  description = "Quota máxima em GB do Azure File Share da sessão do WhatsApp."
  type        = number

  validation {
    condition     = var.file_share_quota_gb >= 1 && var.file_share_quota_gb <= 5120
    error_message = "A quota do File Share (file_share_quota_gb) deve estar entre 1 e 5120 GB."
  }
}

variable "cosmosdb_account_name" {
  description = "Nome globalmente único da conta Azure Cosmos DB (API NoSQL)."
  type        = string

  validation {
    condition     = can(regex("^[a-z0-9](?:[a-z0-9-]{1,42}[a-z0-9])?$", var.cosmosdb_account_name))
    error_message = "O cosmosdb_account_name deve conter apenas letras minúsculas, números e hífens (3 a 44 caracteres)."
  }
}

variable "cosmosdb_free_tier_enabled" {
  description = "Define se o Free Tier do Azure Cosmos DB (1.000 RU/s e 25 GB gratuitos) deve ser habilitado na conta."
  type        = bool
}

variable "cosmosdb_database_name" {
  description = "Nome do banco de dados SQL/NoSQL no Azure Cosmos DB."
  type        = string
  default     = "criticando-db"
}

variable "cosmosdb_database_throughput" {
  description = "Throughput provisionado (RU/s) compartilhado no nível do banco de dados Cosmos DB."
  type        = number
  default     = 400

  validation {
    condition     = var.cosmosdb_database_throughput >= 400
    error_message = "O throughput compartilhado mínimo do Cosmos DB é 400 RU/s."
  }
}

variable "cosmosdb_containers" {
  description = "Mapa dos containers do Cosmos DB NoSQL e seus respectivos caminhos de Partition Key."
  type        = map(string)
  default = {
    campaigns      = "/narratorEmail"
    achievements   = "/scope"
    trophy_history = "/campaignId"
  }
}

# --- Fase 5: Compute (Azure Container Apps) e Segredos da Aplicação ---

variable "log_analytics_workspace_name" {
  description = "Nome do Azure Log Analytics Workspace vinculado ao Container Apps Environment."
  type        = string
  default     = "log-criticando-prod"

  validation {
    condition     = can(regex("^[a-zA-Z0-9][a-zA-Z0-9-]{2,61}[a-zA-Z0-9]$", var.log_analytics_workspace_name))
    error_message = "O log_analytics_workspace_name deve ter entre 4 e 63 caracteres (letras, números e hífens, sem iniciar ou terminar com hífen)."
  }
}

variable "container_app_environment_name" {
  description = "Nome do Azure Container Apps Environment (plano Consumption)."
  type        = string

  validation {
    condition     = can(regex("^[a-z0-9](?:[a-z0-9-]{0,30}[a-z0-9])?$", var.container_app_environment_name))
    error_message = "O container_app_environment_name deve conter apenas letras minúsculas, números e hífens (até 32 caracteres)."
  }
}

variable "api_container_app_name" {
  description = "Nome do Azure Container App da API backend Java 21."
  type        = string

  validation {
    condition     = can(regex("^[a-z](?:[a-z0-9-]{0,30}[a-z0-9])?$", var.api_container_app_name))
    error_message = "O api_container_app_name deve começar com letra minúscula e conter apenas letras minúsculas, números e hífens (até 32 caracteres)."
  }
}

variable "api_container_image" {
  description = "Imagem OCI no GHCR para o backend Java 21 (ex: ghcr.io/<owner>/criticando-backend:latest)."
  type        = string

  validation {
    condition     = length(trimspace(var.api_container_image)) > 0
    error_message = "A imagem do container da API (api_container_image) não pode ser vazia."
  }
}

variable "whatsapp_container_app_name" {
  description = "Nome do Azure Container App interno do gateway WhatsApp."
  type        = string

  validation {
    condition     = can(regex("^[a-z](?:[a-z0-9-]{0,30}[a-z0-9])?$", var.whatsapp_container_app_name))
    error_message = "O whatsapp_container_app_name deve começar com letra minúscula e conter apenas letras minúsculas, números e hífens (até 32 caracteres)."
  }
}

variable "whatsapp_container_image" {
  description = "Imagem OCI no GHCR para o gateway WhatsApp (ex: ghcr.io/<owner>/criticando-whatsapp-gateway:latest)."
  type        = string

  validation {
    condition     = length(trimspace(var.whatsapp_container_image)) > 0
    error_message = "A imagem do container do gateway WhatsApp (whatsapp_container_image) não pode ser vazia."
  }
}

variable "google_client_id" {
  description = "Client ID do Google OAuth 2.0 utilizado na validação de JWT dos endpoints /api/admin/**."
  type        = string
  sensitive   = true

  validation {
    condition     = length(trimspace(var.google_client_id)) > 0
    error_message = "O google_client_id não pode ser vazio."
  }
}

variable "whatsapp_api_key" {
  description = "Chave secreta compartilhada entre backend e gateway WhatsApp (header X-Api-Key)."
  type        = string
  sensitive   = true

  validation {
    condition     = length(trimspace(var.whatsapp_api_key)) >= 16
    error_message = "A whatsapp_api_key deve possuir pelo menos 16 caracteres."
  }
}

variable "webhook_api_key" {
  description = "Chave secreta compartilhada para autenticar chamadas do gateway ao webhook /api/webhooks/whatsapp (header X-Webhook-Key)."
  type        = string
  sensitive   = true

  validation {
    condition     = length(trimspace(var.webhook_api_key)) >= 16
    error_message = "A webhook_api_key deve possuir pelo menos 16 caracteres."
  }
}

variable "whatsapp_auto_sleep_idle_hours" {
  description = "Horas de inatividade antes de o agendador retornar o gateway WhatsApp para min_replicas = 0."
  type        = number
  default     = 3

  validation {
    condition     = var.whatsapp_auto_sleep_idle_hours >= 1 && var.whatsapp_auto_sleep_idle_hours <= 24
    error_message = "whatsapp_auto_sleep_idle_hours deve estar entre 1 e 24 horas."
  }
}

variable "whatsapp_log_level" {
  description = "Nível de log do gateway WhatsApp (ex: info, warn, error)."
  type        = string
  default     = "info"
}

variable "extra_cors_allowed_origins" {
  description = "Origens CORS extras separadas por vírgula além do endpoint público do Azure Storage Static Website (opcional)."
  type        = string
  default     = ""
}
