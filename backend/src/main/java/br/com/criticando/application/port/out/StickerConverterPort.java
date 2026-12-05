package br.com.criticando.application.port.out;

public interface StickerConverterPort {

    byte[] convertToWebpSticker(byte[] originalImageBytes);
}
