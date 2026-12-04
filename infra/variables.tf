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
