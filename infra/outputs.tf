output "resource_group_name" {
  description = "Nome do Resource Group provisionado."
  value       = azurerm_resource_group.main.name
}

output "cosmosdb_endpoint" {
  description = "Endpoint HTTPS da conta Azure Cosmos DB NoSQL."
  value       = azurerm_cosmosdb_account.main.endpoint
}

output "storage_account_name" {
  description = "Nome da Azure Storage Account utilizada para mídias, frontend estático e persistência da sessão do WhatsApp via Blob Storage."
  value       = azurerm_storage_account.main.name
}

output "storage_blob_endpoint" {
  description = "Endpoint primário do Azure Blob Storage para mídias públicas e sessão privada do gateway WhatsApp."
  value       = azurerm_storage_account.main.primary_blob_endpoint
}

output "whatsapp_session_blob_container_name" {
  description = "Nome do container Blob privado provisionado para persistência da sessão do gateway WhatsApp."
  value       = azurerm_storage_container.whatsapp_session.name
}

output "file_share_name" {
  description = "Nome do Azure File Share provisionado na Storage Account."
  value       = azurerm_storage_share.whatsapp_session.name
}

output "container_app_environment_name" {
  description = "Nome do Azure Container Apps Environment provisionado."
  value       = azurerm_container_app_environment.main.name
}

output "api_container_app_name" {
  description = "Nome do Azure Container App da API backend."
  value       = azurerm_container_app.api.name
}

output "api_url" {
  description = "URL HTTPS pública da API backend no Azure Container Apps."
  value       = trimsuffix("https://${replace(azurerm_container_app.api.ingress[0].fqdn, "/^https?:\\/\\//", "")}", "/")
}

output "whatsapp_container_app_name" {
  description = "Nome do Azure Container App do gateway WhatsApp."
  value       = azurerm_container_app.whatsapp_gateway.name
}

output "whatsapp_gateway_internal_url" {
  description = "URL HTTPS do gateway WhatsApp no Container Apps Environment (protegido por WHATSAPP_API_KEY)."
  value       = "https://${azurerm_container_app.whatsapp_gateway.ingress[0].fqdn}"
}

output "frontend_url" {
  description = "URL HTTPS pública do frontend React no Azure Storage Static Website (primary_web_endpoint sem barra final)."
  value       = trimsuffix(azurerm_storage_account.main.primary_web_endpoint, "/")
}
