package br.com.criticando.domain.exception;

public class WhatsappGatewayStateException extends DomainException {

    private final String errorCode;

    public WhatsappGatewayStateException(String errorCode, String message) {
        super(message);
        this.errorCode = (errorCode == null || errorCode.isBlank())
                ? "WHATSAPP_GATEWAY_STATE_CONFLICT"
                : errorCode.trim();
    }

    public WhatsappGatewayStateException(String errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = (errorCode == null || errorCode.isBlank())
                ? "WHATSAPP_GATEWAY_STATE_CONFLICT"
                : errorCode.trim();
    }

    public String errorCode() {
        return errorCode;
    }
}
