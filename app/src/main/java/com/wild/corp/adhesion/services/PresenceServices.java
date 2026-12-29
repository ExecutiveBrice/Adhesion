package com.wild.corp.adhesion.services;

import com.wild.corp.adhesion.models.*;
import com.wild.corp.adhesion.models.resources.PresenceSeanceResponse;
import com.wild.corp.adhesion.repository.PresenceRepository;
import com.wild.corp.adhesion.repository.SeanceRepository;
import com.wild.corp.adhesion.utils.Status;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@Transactional
public class PresenceServices {

    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    private static final List<ESeance> ETATS_A_COMPLETER = List.of(ESeance.PROGRAMMEE, ESeance.MODIFIEE);

    @Autowired
    PresenceRepository presenceRepository;
    @Autowired
    SeanceRepository seanceRepository;


    public void fillPresences(Adhesion adhesion) {
        if (!doitAvoirDesPresences(adhesion.getStatutActuel())) {
            return;
        }

        LocalDateTime maintenant = LocalDateTime.now(PARIS);
        Stream.of(adhesion.getActivite(), adhesion.getSurClassement())
                .filter(Objects::nonNull)
                .distinct()
                .flatMap(activite -> activite.getSeances().stream())
                .filter(this::estACompleter)
                .filter(seance -> seance.getDebut() != null && seance.getDebut().isAfter(maintenant))
                .forEach(seance -> addPresence(adhesion, seance));
    }

    public void fillPresences(Seance seance) {
        if (!estACompleter(seance)) {
            return;
        }

        participants(seance.getActivite())
                .forEach(adhesion -> addPresence(adhesion, seance));
    }

    private List<Adhesion> participants(Activite activite) {
        return Stream.concat(activite.getAdhesions().stream(), activite.getSousClassement().stream())
                .distinct()
                .filter(adhesion -> doitAvoirDesPresences(adhesion.getStatutActuel()))
                .toList();
    }

    int recalculerParticipantsAVenir(Activite activite, LocalDateTime maintenant) {
        List<Seance> seances = seanceRepository.findByActivite_IdAndDebutAfterAndEtatSeanceIn(
                activite.getId(), maintenant, ETATS_A_COMPLETER);
        List<Adhesion> participants = participants(activite);
        Set<Long> adhesionIds = participants.stream().map(Adhesion::getId).collect(Collectors.toSet());
        for (Seance seance : seances) {
            seance.getPresences().removeIf(presence -> {
                if (presence.getPresence() != null || adhesionIds.contains(presence.getAdhesion().getId())) {
                    return false;
                }
                presence.getAdhesion().getPresences().remove(presence);
                return true;
            });
            participants.forEach(adhesion -> addPresence(adhesion, seance));
        }
        return seances.size();
    }

    List<Long> activitesAvecSeancesAVenir(LocalDateTime maintenant) {
        return seanceRepository.findActivityIdsWithUpcomingSessions(maintenant, ETATS_A_COMPLETER);
    }

    public void supprimerPresencesAVenir(Adhesion adhesion) {
        supprimerPresencesAVenir(adhesion, false);
    }

    void actualiserPresencesApresChangementActivite(Adhesion adhesion) {
        supprimerPresencesAVenir(adhesion, true);
        fillPresences(adhesion);
    }

    private void supprimerPresencesAVenir(Adhesion adhesion, boolean conserverPointagesEtActivitesActuelles) {
        LocalDateTime maintenant = LocalDateTime.now(PARIS);
        adhesion.getPresences().removeIf(presence -> {
            Seance seance = presence.getSeance();
            if (seance == null || seance.getDebut() == null || !seance.getDebut().isAfter(maintenant)) {
                return false;
            }
            if (conserverPointagesEtActivitesActuelles && (presence.getPresence() != null
                    || (seance.getActivite() != null && (seance.getActivite().equals(adhesion.getActivite())
                    || seance.getActivite().equals(adhesion.getSurClassement()))))) {
                return false;
            }

            seance.getPresences().remove(presence);
            return true;
        });
    }

    private boolean estACompleter(Seance seance) {
        return seance.getEtatSeance() != null && ETATS_A_COMPLETER.contains(seance.getEtatSeance());
    }

    static boolean doitAvoirDesPresences(String statut) {
        return !Status.LISTE_ATTENTE.label.equals(statut) && !Status.ANNULEE.label.equals(statut);
    }

    private Presence addPresence(Adhesion adhesion, Seance seance) {
        for (Presence presence : seance.getPresences()) {
            if (presence.getAdhesion() == adhesion || (adhesion.getId() != null && adhesion.equals(presence.getAdhesion()))) {
                return presence;
            }
        }

        Presence presence = new Presence();
        presence.setAdhesion(adhesion);
        presence.setSeance(seance);
        // Une séance nouvellement planifiée n'est pas encore persistée. L'ajouter
        // à une adhésion déjà gérée déclencherait une cascade vers cette séance
        // transitoire. La cascade de la séance persiste alors la présence ; le
        // lien sera ensuite visible via la relation de l'adhésion.
        if (seance.getId() != null) {
            adhesion.getPresences().add(presence);
            presenceRepository.save(presence);
        }
        seance.getPresences().add(presence);
        return presence;
    }

    /**
     * Adds a participant directly to one session. This is used for a person
     * registered by a professor during the session, before their full file is
     * completed.
     */
    public Presence addPresenceForSeance(Adhesion adhesion, Seance seance, boolean present) {
        Presence presence = addPresence(adhesion, seance);
        presence.setPresence(present);
        presence.setDateModification(LocalDate.now());
        return presence;
    }

    public List<PresenceSeanceResponse> getPresences(Long seanceId, String username) {
        getSeanceForManager(seanceId, username);
        return getPresences(seanceId);
    }

    public List<PresenceSeanceResponse> getPresencesForSecretary(Long seanceId) {
        getSeance(seanceId);
        return getPresences(seanceId);
    }

    private List<PresenceSeanceResponse> getPresences(Long seanceId) {
        return presenceRepository.findBySeance_IdOrderByAdhesion_Adherent_NomAscAdhesion_Adherent_PrenomAsc(seanceId)
                .stream().map(PresenceSeanceResponse::from).toList();
    }

    public PresenceSeanceResponse updatePresence(Long seanceId, Long presenceId, boolean present, String username) {
        getSeanceForManager(seanceId, username);
        Presence presence = presenceRepository.findById(presenceId)
                .filter(value -> value.getSeance() != null && seanceId.equals(value.getSeance().getId()))
                .orElseThrow(() -> new IllegalArgumentException("Présence introuvable"));
        presence.setPresence(present);
        presence.setDateModification(LocalDate.now());
        return PresenceSeanceResponse.from(presence);
    }

    public PresenceSeanceResponse updatePresenceForSecretary(Long seanceId, Long presenceId, boolean present) {
        getSeance(seanceId);
        Presence presence = presenceRepository.findById(presenceId)
                .filter(value -> value.getSeance() != null && seanceId.equals(value.getSeance().getId()))
                .orElseThrow(() -> new IllegalArgumentException("Présence introuvable"));
        presence.setPresence(present);
        presence.setDateModification(LocalDate.now());
        return PresenceSeanceResponse.from(presence);
    }

    private Seance getSeanceForManager(Long seanceId, String username) {
        return seanceRepository.findByIdAndManagerUsername(seanceId, username)
                .orElseThrow(() -> new IllegalArgumentException("Séance introuvable"));
    }

    private Seance getSeance(Long seanceId) {
        return seanceRepository.findById(seanceId)
                .orElseThrow(() -> new IllegalArgumentException("Séance introuvable"));
    }

}
