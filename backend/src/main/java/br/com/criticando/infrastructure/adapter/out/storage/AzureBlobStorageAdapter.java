package br.com.criticando.infrastructure.adapter.out.storage;

import br.com.criticando.application.port.out.MediaStoragePort;
import br.com.criticando.domain.exception.DomainException;
import com.azure.core.util.BinaryData;
import com.azure.core.util.Context;
import com.azure.storage.blob.BlobClient;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.models.BlobHttpHeaders;
import com.azure.storage.blob.options.BlobParallelUploadOptions;

import java.util.Objects;

public class AzureBlobStorageAdapter implements MediaStoragePort {

    private final BlobContainerClient blobContainerClient;

    public AzureBlobStorageAdapter(BlobContainerClient blobContainerClient) {
        this.blobContainerClient = Objects.requireNonNull(blobContainerClient, "blobContainerClient é obrigatório.");
    }

    @Override
    public String uploadMedia(String objectName, byte[] content, String contentType) {
        if (objectName == null || objectName.isBlank()) {
            throw new DomainException("O nome do objeto para upload no Blob Storage é obrigatório.");
        }
        if (content == null || content.length == 0) {
            throw new DomainException("O conteúdo binário para upload no Blob Storage é obrigatório.");
        }
        if (contentType == null || contentType.isBlank()) {
            throw new DomainException("O tipo MIME para upload no Blob Storage é obrigatório.");
        }

        BlobClient blobClient = blobContainerClient.getBlobClient(objectName.trim());
        BlobHttpHeaders headers = new BlobHttpHeaders().setContentType(contentType.trim());
        BlobParallelUploadOptions options = new BlobParallelUploadOptions(BinaryData.fromBytes(content))
                .setHeaders(headers);

        blobClient.uploadWithResponse(options, null, Context.NONE);
        return blobClient.getBlobUrl();
    }
}
