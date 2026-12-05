output "resource_group_name" {
  description = "Nome do Resource Group provisionado."
  value       = azurerm_resource_group.main.name
}

output "cosmosdb_endpoint" {
  description = "Endpoint HTTPS da conta Azure Cosmos DB NoSQL."
  value       = azurerm_cosmosdb_account.main.endpoint
}

output "storage_blob_endpoint" {
  description = "Endpoint primário do Azure Blob Storage para URLs públicas de conquistas e figurinhas."
  value       = azurerm_storage_account.main.primary_blob_endpoint
}

output "file_share_name" {
  description = "Nome do Azure File Share provisionado para persistência da sessão do WhatsApp."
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
  value       = "https://${azurerm_container_app.api.ingress[0].fqdn}"
}

output "whatsapp_container_app_name" {
  description = "Nome do Azure Container App interno do gateway WhatsApp."
  value       = azurerm_container_app.whatsapp_gateway.name
}

output "whatsapp_gateway_internal_url" {
  description = "URL HTTPS interna do gateway WhatsApp no Container Apps Environment."
  value       = "https://${azurerm_container_app.whatsapp_gateway.ingress[0].fqdn}"
}

output "static_web_app_name" {
  description = "Nome do Azure Static Web App do frontend React."
  value       = azurerm_static_web_app.frontend.name
}

output "frontend_url" {
  description = "URL HTTPS pública do frontend React no Azure Static Web Apps."
  value       = "https://${azurerm_static_web_app.frontend.default_host_name}"
}
