package com.wild.corp.adhesion.services;

import com.wild.corp.adhesion.models.Activite;
import com.wild.corp.adhesion.models.Adherent;
import com.wild.corp.adhesion.models.Adhesion;
import com.wild.corp.adhesion.models.ESeance;
import com.wild.corp.adhesion.models.Presence;

import com.wild.corp.adhesion.models.Salle;
import com.wild.corp.adhesion.models.Seance;
import com.wild.corp.adhesion.models.Section;
import com.wild.corp.adhesion.models.resources.SeanceResponse;
import com.wild.corp.adhesion.repository.SeanceRepository;
import com.wild.corp.adhesion.utils.Status;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.wild.corp.adhesion.client.vacances.api.DatasetApi;
import org.wild.corp.adhesion.client.vacances.model.Record;
import org.wild.corp.adhesion.client.vacances.model.Records;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SeanceServicesTest {

    @Test
    void exposesPublicCalendarDataWithoutSessionComments() {
        SeanceRepository repository = mock(SeanceRepository.class);
        Activite activite = new Activite();
        activite.setId(5L);
        activite.setNom("Pilates");
        var section = new Section();
        section.setId(12L);
        section.setNom("Bien-être");
        section.setType("NON_COMPETITIVE");
        section.setCouleur("#AB47BC");
        activite.setSection(section);
        activite.setSalle(Salle.builder().id(4L).nom("Salle des sports").adresse("1 rue des Sports")
                .couleur("#4285F4").build());

        Seance seance = new Seance();
        seance.setId(42L);
        seance.setActivite(activite);
        seance.setSalle(activite.getSalle());
        seance.setDebut(LocalDateTime.of(2026, 9, 1, 19, 30));
        seance.setFin(LocalDateTime.of(2026, 9, 1, 20, 30));
        seance.setEtatSeance(ESeance.PROGRAMMEE);
        seance.setCommentaire("Information interne");
        var tache = new com.wild.corp.adhesion.models.TacheSeance();
        tache.setId(3L);
        tache.setNom("Accueil");
        tache.setIcone("handshake");
        tache.setCouleur("#AB47BC");
        var responsable = new Adherent();
        responsable.setId(9L);
        responsable.setNom("Dupont");
        responsable.setPrenom("Alice");
        seance.getResponsabilites().add(new com.wild.corp.adhesion.models.ResponsabiliteSeance(tache, responsable));

        when(repository.findAllByDebutGreaterThanEqualAndDebutLessThanOrderByDebut(
                LocalDateTime.of(2026, 8, 31, 0, 0),
                LocalDateTime.of(2026, 10, 12, 0, 0)))
                .thenReturn(List.of(seance));
        SeanceServices service = serviceWithRepository(repository);

        var calendrier = service.getCalendrier(
                LocalDate.of(2026, 8, 31), LocalDate.of(2026, 10, 11));

        assertThat(calendrier).singleElement().satisfies(evenement -> {
            assertThat(evenement.activiteNom()).isEqualTo("Pilates");
            assertThat(evenement.activiteNomCourt()).isEqualTo("Pilates");
            assertThat(evenement.descriptif()).isNull();
            assertThat(evenement.responsabilites()).singleElement().satisfies(responsabilite -> {
                assertThat(responsabilite.getTache().getIcone()).isEqualTo("handshake");
                assertThat(responsabilite.getTache().getCouleur()).isEqualTo("#AB47BC");
                assertThat(responsabilite.getAdherentResponse().prenom()).isEqualTo("Alice");
            });
            assertThat(evenement.sectionId()).isEqualTo(12L);
            assertThat(evenement.sectionNom()).isEqualTo("Bien-être");
            assertThat(evenement.couleurSection()).isEqualTo("#AB47BC");
            assertThat(evenement.salle()).isEqualTo("Salle des sports");
            assertThat(evenement.adresseSalle()).isEqualTo("1 rue des Sports");
            assertThat(evenement.couleurSalle()).isEqualTo("#4285F4");
            assertThat(evenement.debut()).isEqualTo(LocalDateTime.of(2026, 9, 1, 19, 30));
        });
    }

    @Test
    void exposesTheActivityIdAndTheActualRoomOfEachExternalCalendarSession() {
        SeanceRepository repository = mock(SeanceRepository.class);
        Activite activite = new Activite();
        activite.setId(5L);
        activite.setNom("Pilates");
        activite.setSalle(Salle.builder().id(4L).nom("Salle habituelle").build());

        LocalDate date = LocalDate.of(2026, 9, 1);
        Seance seance = new Seance();
        seance.setActivite(activite);
        seance.setDescriptif("Débutants");
        seance.setDebut(date.atTime(18, 0));
        seance.setSalle(Salle.builder().id(7L).nom("Gymnase").adresse("1 rue des Sports").couleur("#4285F4").build());

        Seance sansSalle = new Seance();
        sansSalle.setActivite(activite);
        sansSalle.setDebut(date.atTime(19, 0));

        when(repository.findAllByDebutGreaterThanEqualAndDebutLessThanOrderByDebut(
                date.atStartOfDay(), date.plusDays(1).atStartOfDay())).thenReturn(List.of(seance, sansSalle));

        assertThat(serviceWithRepository(repository).getCalendrierExterne(date, date)).satisfiesExactly(
                evenement -> {
                    assertThat(evenement.titre()).isEqualTo("Pilates – Débutants");
                    assertThat(evenement.activite().id()).isEqualTo(5L);
                    assertThat(evenement.activite().nom()).isEqualTo("Pilates");
                    assertThat(evenement.salle().id()).isEqualTo(7L);
                    assertThat(evenement.salle().nom()).isEqualTo("Gymnase");
                },
                evenement -> {
                    assertThat(evenement.activite().id()).isEqualTo(5L);
                    assertThat(evenement.salle()).isNull();
                });
    }

    @Test
    void returnsOnlySessionsForTheRequestedAdherent() {
        SeanceRepository repository = mock(SeanceRepository.class);
        Activite activite = new Activite();
        activite.setNom("Yoga");
        Seance seance = new Seance();
        seance.setId(15L);
        seance.setActivite(activite);
        seance.setDebut(LocalDateTime.of(2026, 9, 8, 18, 0));
        seance.setFin(LocalDateTime.of(2026, 9, 8, 19, 0));

        LocalDateTime debut = LocalDateTime.of(2026, 9, 1, 0, 0);
        LocalDateTime fin = LocalDateTime.of(2026, 10, 1, 0, 0);
        List<String> statutsExclus = List.of(Status.LISTE_ATTENTE.label, Status.ANNULEE.label);
        when(repository.findAllByAdherentAndStatutNonExcluAndDebutBetweenOrderByDebut(
                9L, statutsExclus, debut, fin)).thenReturn(List.of(seance));
        SeanceServices service = serviceWithRepository(repository);

        var calendrier = service.getCalendrierForAdherent(
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 30), 9L);

        assertThat(calendrier).extracting(evenement -> evenement.id()).containsExactly(15L);
        assertThat(calendrier.getFirst().couleurSection()).isNull();
        verify(repository).findAllByAdherentAndStatutNonExcluAndDebutBetweenOrderByDebut(
                9L, statutsExclus, debut, fin);
        verify(repository, never()).findAllByTribuAndStatutNonExcluAndDebutBetweenOrderByDebut(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void returnsSessionObjectsForTheRequestedAdherentAndPeriod() {
        SeanceRepository repository = mock(SeanceRepository.class);
        Seance seance = new Seance();
        seance.setId(15L);
        seance.setEtatSeance(ESeance.PROGRAMMEE);
        seance.setDebut(LocalDateTime.of(2026, 9, 8, 18, 0));
        seance.setFin(LocalDateTime.of(2026, 9, 8, 19, 0));
        Adherent adherent = new Adherent();
        adherent.setId(9L);
        Adhesion adhesion = new Adhesion();
        adhesion.setAdherent(adherent);
        Presence presence = new Presence();
        presence.setId(22L);
        presence.setAdhesion(adhesion);
        presence.setSeance(seance);
        presence.setPresence(false);
        Adherent autreAdherent = new Adherent();
        autreAdherent.setId(10L);
        Adhesion autreAdhesion = new Adhesion();
        autreAdhesion.setAdherent(autreAdherent);
        Presence autrePresence = new Presence();
        autrePresence.setId(23L);
        autrePresence.setAdhesion(autreAdhesion);
        autrePresence.setSeance(seance);
        autrePresence.setPresence(true);
        seance.getPresences().add(autrePresence);
        seance.getPresences().add(presence);

        LocalDateTime debut = LocalDateTime.of(2026, 9, 1, 0, 0);
        LocalDateTime fin = LocalDateTime.of(2026, 10, 1, 0, 0);
        List<String> statutsExclus = List.of(Status.LISTE_ATTENTE.label, Status.ANNULEE.label);
        when(repository.findAllByAdherentAndStatutNonExcluAndDebutBetweenOrderByDebut(
                9L, statutsExclus, debut, fin)).thenReturn(List.of(seance));
        SeanceServices service = serviceWithRepository(repository);

        List<SeanceResponse> seances = service.getSeancesForAdherent(
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 30), 9L);

        assertThat(seances).singleElement().satisfies(response -> {
            assertThat(response.id()).isEqualTo(15L);
            assertThat(response.debut()).isEqualTo(LocalDateTime.of(2026, 9, 8, 18, 0));
            assertThat(response.fin()).isEqualTo(LocalDateTime.of(2026, 9, 8, 19, 0));
            assertThat(response.presence()).isSameAs(presence);
            assertThat(response.presence().getPresence()).isFalse();
        });
        verify(repository).findAllByAdherentAndStatutNonExcluAndDebutBetweenOrderByDebut(
                9L, statutsExclus, debut, fin);
    }

    @Test
    void marksOnlyScheduledOrModifiedSessionsFromTheRequestedDayAsCompleted() {
        SeanceRepository repository = mock(SeanceRepository.class);
        LocalDate date = LocalDate.of(2026, 8, 6);
        when(repository.updateEtatForDebutBetweenAndEtatIn(
                date.atStartOfDay(), date.plusDays(1).atStartOfDay(),
                List.of(ESeance.PROGRAMMEE, ESeance.MODIFIEE), ESeance.REALISEE)).thenReturn(2);
        SeanceServices service = serviceWithRepository(repository);

        int updated = service.realiserSeancesDu(date);

        assertThat(updated).isEqualTo(2);
        verify(repository).updateEtatForDebutBetweenAndEtatIn(
                date.atStartOfDay(), date.plusDays(1).atStartOfDay(),
                List.of(ESeance.PROGRAMMEE, ESeance.MODIFIEE), ESeance.REALISEE);
    }

    private SeanceServices serviceWithRepository(SeanceRepository repository) {
        SeanceServices service = new SeanceServices();
        service.seanceRepository = repository;
        service.presenceServices = mock(PresenceServices.class);
        return service;
    }

}
