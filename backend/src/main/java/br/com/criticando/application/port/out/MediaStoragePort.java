package br.com.criticando.application.port.out;

public interface MediaStoragePort {

    String uploadMedia(String objectName, byte[] content, String contentType);
}
