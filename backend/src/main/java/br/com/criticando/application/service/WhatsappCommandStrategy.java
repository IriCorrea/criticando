package br.com.criticando.application.service;

import br.com.criticando.application.port.in.ProcessWhatsappCommandUseCase.IncomingWhatsappMessage;
import br.com.criticando.domain.model.Campaign;

public interface WhatsappCommandStrategy {

    String commandKey();

    String execute(Campaign campaign, IncomingWhatsappMessage message);
}
