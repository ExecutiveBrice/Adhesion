package com.wild.corp.adhesion.services;

import com.wild.corp.adhesion.models.*;
import com.wild.corp.adhesion.models.resources.PresenceSeanceResponse;
import com.wild.corp.adhesion.repository.PresenceRepository;
import com.wild.corp.adhesion.repository.SeanceRepository;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Transactional
public class PresenceServices {

    @Autowired
    PresenceRepository presenceRepository;
    @Autowired
    SeanceRepository seanceRepository;
    private void addPresence(Adhesion adhesion, Seance seance) {
        boolean alreadyExists = adhesion.getPresences().stream()
                .anyMatch(presence -> presence.getSeance() == seance
                        || (presence.getSeance() != null && presence.getSeance().equals(seance)))
                || seance.getPresences().stream()
                .anyMatch(presence -> presence.getAdhesion() == adhesion
                        || (presence.getAdhesion() != null && presence.getAdhesion().equals(adhesion)));
        if (alreadyExists) {
            return;
        }

        Presence presence = new Presence();
        presence.setAdhesion(adhesion);
        presence.setSeance(seance);
        // Un événement nouvellement planifiée n'est pas encore persistée. L'ajouter
        // à une adhésion déjà gérée déclencherait une cascade vers cet événement
        // transitoire. La cascade de l’événement persiste alors la présence ; le
        // lien sera ensuite visible via la relation de l'adhésion.
        if (seance.getId() != null) {
            adhesion.getPresences().add(presence);
        }
        seance.getPresences().add(presence);
    }

    /**
     * Adds a participant directly to one session. This is used for a person
     * registered by a professor during the session, before their full file is
     * completed.
     */
    public Presence addPresenceForSeance(Adhesion adhesion, Seance seance, boolean present) {
        addPresence(adhesion, seance);
        Presence presence = seance.getPresences().stream()
                .filter(p -> p.getAdhesion().equals(adhesion)).findFirst().orElseThrow();
        presence.setPresence(present);
        presence.setDateModification(LocalDate.now());
        return presenceRepository.save(presence);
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
                .orElseThrow(() -> new IllegalArgumentException("Événement introuvable"));
    }

    private Seance getSeance(Long seanceId) {
        return seanceRepository.findById(seanceId)
                .orElseThrow(() -> new IllegalArgumentException("Événement introuvable"));
    }

    void removeObsoletePresences(Seance session, List<Adhesion> participants) {
        Map<Long, Adhesion> current = participants.stream()
                .collect(Collectors.toMap(a -> a.getAdherent().getId(), a -> a));
        List<Presence> obsolete = session.getPresences().stream()
                .filter(p -> p.getPresence() == null && !p.getAdhesion().equals(current.get(p.getAdhesion().getAdherent().getId())))
                .toList();
        for (Presence presence : obsolete) {
            session.getPresences().remove(presence);
            presence.getAdhesion().getPresences().remove(presence);
            presenceRepository.delete(presence);
        }
        for (Presence presence : session.getPresences()) {
            Adhesion membership = current.get(presence.getAdhesion().getAdherent().getId());
            if (membership != null) presence.setAdhesion(membership);
        }
    }

    void addNewParticipant(Adhesion adhesion, Seance seance) {
        Adherent participant = adhesion.getAdherent();
        ConvocationEquipe invitation = seance.getConvocationsEquipe().stream()
                .filter(ConvocationEquipe::isParticipant)
                .filter(c -> c.getAdherent().equals(participant))
                .findFirst().orElse(null);
        if (invitation != null && !invitation.isSelectionnee()) return;

        Presence presence = seance.getPresences().stream()
                .filter(p -> p.getAdhesion().getAdherent().equals(participant)).findFirst().orElse(null);
        if (presence == null) {
            presence = new Presence();
            presence.setAdhesion(invitation == null ? adhesion : invitation.getAdhesion());
            presence.setSeance(seance);
            presenceRepository.save(presence);
            seance.getPresences().add(presence);
            presence.getAdhesion().getPresences().add(presence);
        }
        if (invitation == null) {
            invitation = new ConvocationEquipe();
            invitation.setSeance(seance);
            invitation.setAdherent(participant);
            invitation.setAdhesion(presence.getAdhesion());
            invitation.setSelectionnee(true);
            seance.getConvocationsEquipe().add(invitation);
        }
    }

    public void fillPresences(Seance event) {
        TeamRoster.participants(event).forEach(adhesion -> addPresence(adhesion, event));
    }

}
