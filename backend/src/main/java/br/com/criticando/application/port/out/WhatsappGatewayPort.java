package br.com.criticando.application.port.out;

public interface WhatsappGatewayPort {

    void sendSticker(String whatsappTarget, String stickerWebpUrl);

    void sendTextMessage(String whatsappTarget, String message);
}
