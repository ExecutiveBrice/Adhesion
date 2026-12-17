package com.wild.corp.adhesion.repository;

import com.wild.corp.adhesion.models.EvenementMateriel;
import com.wild.corp.adhesion.models.resources.ReservationSalleCalendrierResponse;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;

public interface EvenementMaterielRepository extends JpaRepository<EvenementMateriel, Long> {
    @Query("""
            select new com.wild.corp.adhesion.models.resources.ReservationSalleCalendrierResponse(
                e.id, e.nom, e.debut, e.fin, s.nom, s.adresse, s.couleur)
            from EvenementMateriel e join e.salle s
            where e.debut < :fin and e.fin > :debut
            order by e.debut, e.id
            """)
    List<ReservationSalleCalendrierResponse> findReservationsSalle(LocalDateTime debut, LocalDateTime fin);
}
