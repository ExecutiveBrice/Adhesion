package com.wild.corp.adhesion.repository;

import com.wild.corp.adhesion.models.Seance;
import com.wild.corp.adhesion.models.ESeance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface SeanceRepository extends JpaRepository<Seance, Long> {

    Optional<Seance> findByIdAndActivite_Id(Long id, Long activiteId);

    List<Seance> findByActivite_IdAndDebutAfterAndEtatSeanceIn(
            Long activiteId, LocalDateTime debut, List<ESeance> etats);

    @Query("select distinct s.activite.id from Seance s where s.activite is not null " +
            "and s.debut > :debut and s.etatSeance in :etats order by s.activite.id")
    List<Long> findActivityIdsWithUpcomingSessions(@Param("debut") LocalDateTime debut,
                                                   @Param("etats") List<ESeance> etats);

    List<Seance> findAllByDebutGreaterThanEqualAndDebutLessThanOrderByDebut(
            LocalDateTime debut, LocalDateTime fin);

    @Query("select distinct s from Seance s join s.activite a left join s.planification planification " +
            "left join planification.profs pp left join pp.user ppu " +
            "left join planification.referents pr left join pr.user pru " +
            "left join a.profs p left join p.user pu left join a.referents r left join r.user ru " +
            "where (ppu.username = :username or pru.username = :username " +
            "or (planification is null and (pu.username = :username or ru.username = :username))) " +
            "and s.debut >= :debut and s.debut < :fin order by s.debut")
    List<Seance> findTodayByProfessorUsername(@Param("username") String username,
            @Param("debut") LocalDateTime debut, @Param("fin") LocalDateTime fin);

    @Query("select distinct s from Seance s join s.activite a left join s.planification planification " +
            "left join planification.profs pp left join pp.user ppu " +
            "left join planification.referents pr left join pr.user pru " +
            "left join a.profs p left join p.user pu left join a.referents r left join r.user ru " +
            "where s.id = :seanceId and (ppu.username = :username or pru.username = :username " +
            "or (planification is null and (pu.username = :username or ru.username = :username)))")
    Optional<Seance> findByIdAndManagerUsername(@Param("seanceId") Long seanceId, @Param("username") String username);

    @Query("select s from Seance s where s.debut >= :debut and s.debut < :fin and exists (" +
            "select ad.id from Adhesion ad where (ad.activite = s.activite or ad.surClassement = s.activite) " +
            "and ad.adherent.tribu.uuid = :tribuUuid and ad.statutActuel not in :statutsExclus) order by s.debut")
    List<Seance> findAllByTribuAndStatutNonExcluAndDebutBetweenOrderByDebut(@Param("tribuUuid") java.util.UUID tribuUuid,
            @Param("statutsExclus") List<String> statutsExclus,
            @Param("debut") LocalDateTime debut, @Param("fin") LocalDateTime fin);

    @Query("select s from Seance s where s.debut >= :debut and s.debut < :fin and exists (" +
            "select ad.id from Adhesion ad where (ad.activite = s.activite or ad.surClassement = s.activite) " +
            "and ad.adherent.id = :adherentId and ad.statutActuel not in :statutsExclus) order by s.debut")
    List<Seance> findAllByAdherentAndStatutNonExcluAndDebutBetweenOrderByDebut(
            @Param("adherentId") Long adherentId,
            @Param("statutsExclus") List<String> statutsExclus,
            @Param("debut") LocalDateTime debut, @Param("fin") LocalDateTime fin);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Seance s set s.etatSeance = :etat where s.id = :id and s.activite.id = :activiteId")
    int updateEtat(@Param("id") Long id, @Param("activiteId") Long activiteId, @Param("etat") ESeance etat);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Seance s set s.etatSeance = :etatRealisee " +
            "where s.debut >= :debut and s.debut < :fin and s.etatSeance in :etatsARealiser")
    int updateEtatForDebutBetweenAndEtatIn(@Param("debut") LocalDateTime debut,
                                            @Param("fin") LocalDateTime fin,
                                            @Param("etatsARealiser") List<ESeance> etatsARealiser,
                                            @Param("etatRealisee") ESeance etatRealisee);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Seance s set s.etatSeance = :etatRealisee " +
            "where s.debut < :fin and s.etatSeance in :etatsARealiser")
    int updateEtatForDebutBeforeAndEtatIn(@Param("fin") LocalDateTime fin,
                                          @Param("etatsARealiser") List<ESeance> etatsARealiser,
                                          @Param("etatRealisee") ESeance etatRealisee);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Seance s set s.commentaire = :commentaire where s.id = :id and s.activite.id = :activiteId")
    int updateCommentaire(@Param("id") Long id, @Param("activiteId") Long activiteId,
                          @Param("commentaire") String commentaire);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Seance s set s.debut = :debut, s.fin = :fin where s.id = :id and s.activite.id = :activiteId")
    int updateHoraire(@Param("id") Long id, @Param("activiteId") Long activiteId,
                      @Param("debut") LocalDateTime debut, @Param("fin") LocalDateTime fin);
}
