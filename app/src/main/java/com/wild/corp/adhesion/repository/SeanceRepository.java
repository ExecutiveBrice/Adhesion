package com.wild.corp.adhesion.repository;
import com.wild.corp.adhesion.models.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.*;
/** Events retain their historical table and identifiers during the model migration. */
public interface SeanceRepository extends JpaRepository<Seance, Long> {
    Optional<Seance> findByIdAndActivite_Id(Long id, Long activiteId);
    List<Seance> findByActivite_IdOrderByDebutAsc(Long activiteId);
    List<Seance> findByActivite_IdAndDebutAfterAndEtatSeanceIn(Long activiteId, LocalDateTime debut, List<ESeance> etats);
    @Query("select distinct s.activite.id from Seance s where s.activite is not null and s.debut > :debut "
            + "and s.etatSeance in :etats order by s.activite.id")
    List<Long> findActivityIdsWithUpcomingSessions(@Param("debut") LocalDateTime debut, @Param("etats") List<ESeance> etats);
    List<Seance> findAllByDebutGreaterThanEqualAndDebutLessThanOrderByDebut(LocalDateTime debut, LocalDateTime fin);
    String MANAGED_SECTION = "exists (select section.id from Section section join section.referents manager "
            + "where section = s.activite.section and manager.username = :username)";

    @Query("select s from Seance s where s.debut >= :debut and s.debut < :fin and " + MANAGED_SECTION + " order by s.debut")
    List<Seance> findByManagedSectionAndDate(@Param("username") String username,
            @Param("debut") LocalDateTime debut, @Param("fin") LocalDateTime fin);

    @Query("select s from Seance s where s.id = :id and " + MANAGED_SECTION)
    Optional<Seance> findByIdAndManagedSection(@Param("id") Long id, @Param("username") String username);

    String MANAGER = "(exists (select t.id from Equipe t join t.encadrants e where t member of s.equipes and e.user.username = :username) "
            + "or exists (select t.id from Equipe t join t.referents e where t member of s.equipes and e.user.username = :username))";
    String CURRENT_ACTIVITY = "and (p.adhesion.activite = s.activite or p.adhesion.surClassement = s.activite) ";
    @Query("select s from Seance s where " + MANAGER + " and s.debut >= :debut and s.debut < :fin order by s.debut")
    List<Seance> findTodayByProfessorUsername(@Param("username") String username, @Param("debut") LocalDateTime debut, @Param("fin") LocalDateTime fin);
    @Query("select s from Seance s where s.id = :seanceId and " + MANAGER)
    Optional<Seance> findByIdAndManagerUsername(@Param("seanceId") Long id, @Param("username") String username);
    @Query("select s from Seance s where s.debut >= :debut and s.debut < :fin and (exists (select p.id from Presence p where p.seance = s "
            + "and p.adhesion.adherent.tribu.uuid = :tribuUuid and p.adhesion.statutActuel not in :statutsExclus "
            + CURRENT_ACTIVITY
            + "and not exists (select c.id from ConvocationEquipe c where c.seance = s and c.adherent = p.adhesion.adherent and c.objet = 'PARTICIPANT' and c.selectionnee = false)) "
            + "or exists (select c.id from ConvocationEquipe c where c.seance = s and c.adherent.tribu.uuid = :tribuUuid "
            + "and c.objet <> 'PARTICIPANT' and c.selectionnee = true and c.publication is not null)) order by s.debut")
    List<Seance> findAllByTribuAndStatutNonExcluAndDebutBetweenOrderByDebut(@Param("tribuUuid") UUID tribuUuid,
            @Param("statutsExclus") List<String> excluded, @Param("debut") LocalDateTime debut, @Param("fin") LocalDateTime fin);
    @Query("select s from Seance s where s.debut >= :debut and s.debut < :fin and (exists (select p.id from Presence p where p.seance = s "
            + "and p.adhesion.adherent.id = :adherentId and p.adhesion.statutActuel not in :statutsExclus "
            + CURRENT_ACTIVITY
            + "and not exists (select c.id from ConvocationEquipe c where c.seance = s and c.adherent = p.adhesion.adherent and c.objet = 'PARTICIPANT' and c.selectionnee = false)) "
            + "or exists (select c.id from ConvocationEquipe c where c.seance = s and c.adherent.id = :adherentId "
            + "and c.objet <> 'PARTICIPANT' and c.selectionnee = true and c.publication is not null)) order by s.debut")
    List<Seance> findAllByAdherentAndStatutNonExcluAndDebutBetweenOrderByDebut(@Param("adherentId") Long id,
            @Param("statutsExclus") List<String> excluded, @Param("debut") LocalDateTime debut, @Param("fin") LocalDateTime fin);
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Seance s set s.etatSeance = :etatRealisee where s.debut >= :debut and s.debut < :fin and s.etatSeance in :etatsARealiser")
    int updateEtatForDebutBetweenAndEtatIn(@Param("debut") LocalDateTime debut, @Param("fin") LocalDateTime fin,
            @Param("etatsARealiser") List<ESeance> states, @Param("etatRealisee") ESeance completed);
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Seance s set s.etatSeance = :etatRealisee where s.debut < :fin and s.etatSeance in :etatsARealiser")
    int updateEtatForDebutBeforeAndEtatIn(@Param("fin") LocalDateTime fin, @Param("etatsARealiser") List<ESeance> states, @Param("etatRealisee") ESeance completed);
}
