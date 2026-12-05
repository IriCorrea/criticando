package br.com.criticando.application.port.in;

public interface ProcessWhatsappCommandUseCase {

    WhatsappCommandResult processIncomingMessage(IncomingWhatsappMessage message);

    record IncomingWhatsappMessage(
            String chatId,
            String text,
            boolean fromMe
    ) {
    }

    record WhatsappCommandResult(
            boolean processed,
            String command,
            String message
    ) {
        public static WhatsappCommandResult ignored(String reason) {
            return new WhatsappCommandResult(false, null, reason);
        }

        public static WhatsappCommandResult executed(String command, String message) {
            return new WhatsappCommandResult(true, command, message);
        }
    }
}
