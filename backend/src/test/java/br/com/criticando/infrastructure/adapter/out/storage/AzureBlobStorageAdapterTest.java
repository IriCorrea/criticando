package br.com.criticando.infrastructure.adapter.out.storage;

import com.azure.core.http.rest.Response;
import com.azure.core.util.Context;
import com.azure.storage.blob.BlobClient;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.models.BlockBlobItem;
import com.azure.storage.blob.options.BlobParallelUploadOptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AzureBlobStorageAdapterTest {

    @Test
    @DisplayName("Deve enviar arquivo para o Azure Blob Storage preservando Content-Type e retornar URL pública")
    @SuppressWarnings("unchecked")
    void shouldUploadBlobWithContentTypeAndReturnUrl() {
        BlobContainerClient containerClient = mock(BlobContainerClient.class);
        BlobClient blobClient = mock(BlobClient.class);
        Response<BlockBlobItem> uploadResponse = mock(Response.class);

        when(containerClient.getBlobClient("sticker-123.webp")).thenReturn(blobClient);
        when(blobClient.uploadWithResponse(any(BlobParallelUploadOptions.class), isNull(), eq(Context.NONE)))
                .thenReturn(uploadResponse);
        when(blobClient.getBlobUrl()).thenReturn("https://storage.example.test/achievements/sticker-123.webp");

        AzureBlobStorageAdapter adapter = new AzureBlobStorageAdapter(containerClient);

        String url = adapter.uploadMedia(
                "sticker-123.webp",
                "RIFF....WEBP".getBytes(StandardCharsets.UTF_8),
                "image/webp"
        );

        assertThat(url).isEqualTo("https://storage.example.test/achievements/sticker-123.webp");

        ArgumentCaptor<BlobParallelUploadOptions> captor = ArgumentCaptor.forClass(BlobParallelUploadOptions.class);
        verify(blobClient).uploadWithResponse(captor.capture(), isNull(), eq(Context.NONE));
        assertThat(captor.getValue().getHeaders().getContentType()).isEqualTo("image/webp");
    }
}
