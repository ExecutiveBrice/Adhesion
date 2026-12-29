package com.wild.corp.adhesion.services;

import com.wild.corp.adhesion.models.Activite;
import com.wild.corp.adhesion.models.Adhesion;
import com.wild.corp.adhesion.models.ESeance;
import com.wild.corp.adhesion.models.Seance;
import com.wild.corp.adhesion.models.Presence;
import com.wild.corp.adhesion.repository.PresenceRepository;
import com.wild.corp.adhesion.utils.Status;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class PresenceServicesTest {

    private final PresenceServices presenceServices = new PresenceServices();

    @BeforeEach
    void setUp() {
        presenceServices.presenceRepository = mock(PresenceRepository.class);
    }

    @Test
    void createsAPresenceForEachExistingSessionWhenAnAdhesionIsValidated() {
        Activite activite = new Activite();
        Seance firstSeance = session(activite, 1L);
        Seance secondSeance = session(activite, 2L);
        activite.getSeances().add(firstSeance);
        activite.getSeances().add(secondSeance);
        Adhesion adhesion = adhesion(activite, Status.VALIDEE.label);

        presenceServices.fillPresences(adhesion);

        assertThat(adhesion.getPresences()).hasSize(2);
        assertThat(firstSeance.getPresences()).singleElement().satisfies(presence ->
                assertThat(presence.getAdhesion()).isSameAs(adhesion));
        assertThat(secondSeance.getPresences()).singleElement().satisfies(presence ->
                assertThat(presence.getAdhesion()).isSameAs(adhesion));
    }

    @Test
    void doesNotCreatePresencesForAWaitingListOrCancelledAdhesion() {
        Activite activite = new Activite();
        Seance seance = session(activite, 1L);
        activite.getSeances().add(seance);
        Adhesion waitingListAdhesion = adhesion(activite, Status.LISTE_ATTENTE.label);
        Adhesion cancelledAdhesion = adhesion(activite, Status.ANNULEE.label);

        presenceServices.fillPresences(waitingListAdhesion);
        presenceServices.fillPresences(cancelledAdhesion);

        assertThat(seance.getPresences()).isEmpty();
        assertThat(waitingListAdhesion.getPresences()).isEmpty();
        assertThat(cancelledAdhesion.getPresences()).isEmpty();
    }

    @Test
    void createsPresencesForScheduledAndRescheduledSessionsWhenAnAdhesionIsValidated() {
        Activite activite = new Activite();
        Seance scheduledSeance = session(activite, 1L);
        Seance rescheduledSeance = session(activite, 4L);
        rescheduledSeance.setEtatSeance(ESeance.MODIFIEE);
        Seance completedSeance = session(activite, 2L);
        completedSeance.setEtatSeance(ESeance.REALISEE);
        Seance cancelledSeance = session(activite, 3L);
        cancelledSeance.setEtatSeance(ESeance.ANNULEE);
        Seance pastSeance = session(activite, 5L);
        pastSeance.setDebut(LocalDateTime.now(ZoneId.of("Europe/Paris")).minusDays(1));
        activite.getSeances().addAll(java.util.List.of(
                scheduledSeance, rescheduledSeance, completedSeance, cancelledSeance, pastSeance));
        Adhesion adhesion = adhesion(activite, Status.VALIDEE.label);

        presenceServices.fillPresences(adhesion);

        assertThat(scheduledSeance.getPresences()).singleElement();
        assertThat(rescheduledSeance.getPresences()).singleElement();
        assertThat(completedSeance.getPresences()).isEmpty();
        assertThat(cancelledSeance.getPresences()).isEmpty();
        assertThat(pastSeance.getPresences()).isEmpty();
    }

    @Test
    void createsAPresenceForEachAdhesionExceptWaitingListAndCancelledWhenASessionIsAdded() {
        Activite activite = new Activite();
        Adhesion validatedAdhesion = adhesion(activite, Status.VALIDEE.label);
        Adhesion pendingAdhesion = adhesion(activite, Status.ATTENTE_ADHERENT.label);
        Adhesion returnedAdhesion = adhesion(activite, Status.RETOUR_COMITE.label);
        Adhesion waitingListAdhesion = adhesion(activite, Status.LISTE_ATTENTE.label);
        Adhesion cancelledAdhesion = adhesion(activite, Status.ANNULEE.label);
        validatedAdhesion.setId(1L);
        pendingAdhesion.setId(2L);
        returnedAdhesion.setId(3L);
        waitingListAdhesion.setId(4L);
        cancelledAdhesion.setId(5L);
        activite.getAdhesions().addAll(java.util.List.of(
                validatedAdhesion, pendingAdhesion, returnedAdhesion, waitingListAdhesion, cancelledAdhesion));
        Seance seance = session(activite, 1L);

        presenceServices.fillPresences(seance);

        assertThat(seance.getPresences()).hasSize(3);
        assertThat(seance.getPresences()).allSatisfy(presence -> {
            assertThat(presence.getPresence()).isNull();
            assertThat(presence.getPresencePrevue()).isNull();
        });
        assertThat(seance.getPresences()).anyMatch(presence -> presence.getAdhesion() == validatedAdhesion);
        assertThat(seance.getPresences()).anyMatch(presence -> presence.getAdhesion() == pendingAdhesion);
        assertThat(seance.getPresences()).anyMatch(presence -> presence.getAdhesion() == returnedAdhesion);
        assertThat(validatedAdhesion.getPresences()).hasSize(1);
        assertThat(pendingAdhesion.getPresences()).hasSize(1);
        assertThat(returnedAdhesion.getPresences()).hasSize(1);
        assertThat(waitingListAdhesion.getPresences()).isEmpty();
        assertThat(cancelledAdhesion.getPresences()).isEmpty();
    }

    @Test
    void doesNotCreateDuplicatePresences() {
        Activite activite = new Activite();
        Seance seance = session(activite, 3L);
        activite.getSeances().add(seance);
        Adhesion adhesion = adhesion(activite, Status.VALIDEE.label);

        presenceServices.fillPresences(adhesion);
        presenceServices.fillPresences(adhesion);

        assertThat(adhesion.getPresences()).singleElement();
        assertThat(seance.getPresences()).singleElement();
    }

    @Test
    void addsANewParticipantAsPresentForTheCurrentSession() {
        Activite activite = new Activite();
        Adhesion adhesion = adhesion(activite, Status.ATTENTE_ADHERENT.label);
        Seance seance = session(activite, 1L);

        Presence presence = presenceServices.addPresenceForSeance(adhesion, seance, true);

        assertThat(presence.getAdhesion()).isSameAs(adhesion);
        assertThat(presence.getSeance()).isSameAs(seance);
        assertThat(presence.getPresence()).isTrue();
    }

    @Test
    void marksAnAutomaticallyCreatedPresenceAsPresentWithoutCreatingAnotherRecord() {
        Activite activite = new Activite();
        Seance seance = session(activite, 1L);
        activite.getSeances().add(seance);
        Adhesion adhesion = adhesion(activite, Status.ATTENTE_ADHERENT.label);
        presenceServices.fillPresences(adhesion);
        Presence existingPresence = seance.getPresences().getFirst();
        existingPresence.setPresencePrevue(false);

        assertThat(presenceServices.addPresenceForSeance(adhesion, seance, true)).isSameAs(existingPresence);
        assertThat(existingPresence.getPresence()).isTrue();
        assertThat(existingPresence.getPresencePrevue()).isFalse();
    }

    private Adhesion adhesion(Activite activite, String statut) {
        Adhesion adhesion = new Adhesion();
        adhesion.setActivite(activite);
        adhesion.setStatutActuel(statut);
        return adhesion;
    }

    private Seance session(Activite activite, Long id) {
        Seance seance = new Seance();
        seance.setId(id);
        seance.setActivite(activite);
        seance.setEtatSeance(ESeance.PROGRAMMEE);
        seance.setDebut(LocalDateTime.now(ZoneId.of("Europe/Paris")).plusDays(1));
        return seance;
    }
}
