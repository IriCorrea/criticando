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
