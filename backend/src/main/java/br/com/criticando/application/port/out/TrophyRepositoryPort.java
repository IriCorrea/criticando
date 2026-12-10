package br.com.criticando.application.port.out;

import br.com.criticando.domain.model.Trophy;

import java.util.List;

public interface TrophyRepositoryPort {

    boolean existsById(String trophyId);

    Trophy save(Trophy trophy);

    List<Trophy> findByCampaignId(String campaignId);

    void deleteByCampaignId(String campaignId);
}
