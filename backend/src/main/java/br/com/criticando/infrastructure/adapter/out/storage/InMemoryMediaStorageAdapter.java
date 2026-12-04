package br.com.criticando.infrastructure.adapter.out.storage;

import br.com.criticando.application.port.out.MediaStoragePort;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public class InMemoryMediaStorageAdapter implements MediaStoragePort {

    public record StoredObject(byte[] content, String contentType) {
    }

    private final String baseUrl;
    private final Map<String, StoredObject> objects = new ConcurrentHashMap<>();

    public InMemoryMediaStorageAdapter(String baseUrl) {
        String normalized = (baseUrl == null || baseUrl.isBlank()) ? "http://localhost:8080/local-media" : baseUrl.trim();
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        this.baseUrl = normalized;
    }

    @Override
    public String uploadMedia(String objectName, byte[] content, String contentType) {
        objects.put(objectName, new StoredObject(content.clone(), contentType));
        return "%s/%s".formatted(baseUrl, objectName);
    }

    public Optional<StoredObject> getStoredObject(String objectName) {
        return Optional.ofNullable(objects.get(objectName));
    }
}
