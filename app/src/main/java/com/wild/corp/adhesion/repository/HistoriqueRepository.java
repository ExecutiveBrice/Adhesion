package com.wild.corp.adhesion.repository;

import com.wild.corp.adhesion.models.Historique;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface HistoriqueRepository extends JpaRepository<Historique, Long> {
    java.util.Optional<Historique> findByCampaignId(Long campaignId);

    List<Historique> findBySectionIdOrderByDateEnvoiDesc(Long sectionId);
}
