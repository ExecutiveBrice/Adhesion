package com.wild.corp.adhesion.services;

import com.wild.corp.adhesion.models.Materiel;
import com.wild.corp.adhesion.models.Adherent;
import com.wild.corp.adhesion.models.EmpruntMateriel;
import com.wild.corp.adhesion.models.EvenementMateriel;
import com.wild.corp.adhesion.models.Salle;
import com.wild.corp.adhesion.models.User;
import com.wild.corp.adhesion.models.ERole;
import com.wild.corp.adhesion.models.resources.*;
import com.wild.corp.adhesion.repository.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;

// H2 CHECK expressions retain the connection that created them. A pool keeps
// Liquibase's connection alive while the concurrent persistence tests run.
@DataJpaTest(properties = {
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.datasource.url=jdbc:h2:mem:${random.uuid};DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=false",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password="
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ContextConfiguration(classes = MaterielPersistenceTest.JpaTestApplication.class)
@Import(MaterielServices.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MaterielPersistenceTest {
    @SpringBootConfiguration
    @EnableAutoConfiguration
    @EntityScan(basePackageClasses = Materiel.class)
    @EnableJpaRepositories(basePackageClasses = MaterielRepository.class)
    static class JpaTestApplication {}

    @Autowired private MaterielServices service;
    @Autowired private MaterielRepository materiels;
    @Autowired private ZonageRepository zonages;
    @Autowired private UserRepository users;
    @Autowired private EmpruntMaterielRepository emprunts;
    @Autowired private EvenementMaterielRepository evenements;
    @Autowired private SalleRepository salles;
    @Autowired private AdherentRepository adherents;

    @AfterEach
    void cleanUp() {
        emprunts.deleteAll();
        evenements.deleteAll();
        salles.deleteAll();
        materiels.deleteAll();
        zonages.deleteAll();
        adherents.deleteAll();
        users.deleteAll();
    }

    private Long creerAdherent(String prenom, String nom, ERole... roles) {
        User user = new User(prenom + "@example.org", "password");
        user.getRoles().addAll(List.of(roles));
        Adherent adherent = new Adherent();
        adherent.setPrenom(prenom);
        adherent.setNom(nom);
        adherent.setUser(user);
        return adherents.save(adherent).getId();
    }

    @Test
    void overlappingReservationsAreSavedAndFlaggedUntilTheConflictIsResolved() {
        User membre = users.save(new User("organisateur@example.org", "password"));
        Long camille = creerAdherent("Camille", "Martin", ERole.ROLE_ADMIN, ERole.ROLE_REFERENT);
        Long lea = creerAdherent("Léa", "Dupont", ERole.ROLE_REFERENT);
        Long alex = creerAdherent("Alex", "Bernard", ERole.ROLE_REFERENT);
        Long membreCa = creerAdherent("Robin", "Robert", ERole.ROLE_MEMBRECA);
        Long secretaire = creerAdherent("Claude", "Bodin", ERole.ROLE_SECRETAIRE);
        Long logistique = creerAdherent("Lou", "Rolland", ERole.ROLE_LOGISTIQUE);
        Long adherentOrdinaire = creerAdherent("Paul", "Moulin", ERole.ROLE_USER);
        assertThat(service.getOrganisateursEvenement()).extracting(OrganisateurEvenementResponse::id)
                .containsExactly(alex, secretaire, lea, camille, membreCa, logistique);
        for (String prenom : List.of("Alex", "Claude", "Léa", "Camille", "Robin", "Lou")) {
            assertThat(service.estOrganisateurAutorise(prenom + "@example.org")).isTrue();
        }
        assertThat(service.estOrganisateurAutorise("Paul@example.org")).isFalse();
        assertThat(service.estOrganisateurAutorise(membre.getUsername())).isFalse();
        Long zone = service.createZonage(new ZonageConfiguration(null, "Stock", "#123456")).id();
        Long tables = service.create(new MaterielRequest("Tables", zone, false, 2)).id();
        Long chaises = service.create(new MaterielRequest("Chaises", zone, false, 4)).id();
        LocalDateTime debut = LocalDate.now(ZoneId.of("Europe/Paris")).plusDays(2).atTime(10, 0);
        var demandeTables = List.of(new EvenementMaterielRequest.Reservation(tables, 2));
        assertThatThrownBy(() -> service.creerEvenement(new EvenementMaterielRequest("Réunion", "", adherentOrdinaire,
                debut, debut.plusMinutes(30), demandeTables, null), membre.getUsername()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThat(evenements.count()).isZero();
        var premiere = service.creerEvenement(new EvenementMaterielRequest("Réunion", "Ordre du jour", camille,
                debut, debut.plusMinutes(30), demandeTables, null), membre.getUsername()).getFirst().emprunts().getFirst();
        assertThat(premiere.evenement().organisateur()).isEqualTo("Camille Martin");
        assertThat(evenements.findById(premiere.evenement().id()).orElseThrow().getOrganisateurId()).isEqualTo(camille);
        assertThat(premiere.evenement().fin()).isEqualTo(debut.plusMinutes(30));
        assertThat(premiere.conflit()).isFalse();
        assertThat(service.getDisponibilites(debut, debut.plusHours(1)))
                .filteredOn(m -> m.id().equals(tables)).extracting(DisponibiliteMaterielResponse::quantiteDisponible)
                .containsExactly(0);

        var suivante = service.creerEvenement(new EvenementMaterielRequest("Réunion suivante", "", membreCa,
                debut.plusMinutes(30), debut.plusHours(1), demandeTables, null), membre.getUsername()).getFirst()
                .emprunts().stream().filter(e -> !e.id().equals(premiere.id())).findFirst().orElseThrow();
        assertThat(suivante.conflit()).isFalse();

        var conflit = service.creerEvenement(new EvenementMaterielRequest("Autre réunion", "", alex,
                debut, debut.plusMinutes(30), List.of(new EvenementMaterielRequest.Reservation(chaises, 1),
                new EvenementMaterielRequest.Reservation(tables, 1)), null), membre.getUsername());
        assertThat(evenements.count()).isEqualTo(3);
        assertThat(emprunts.count()).isEqualTo(4);
        var reservationsEnConflit = service.getCalendrier(debut.toLocalDate(), debut.toLocalDate()).stream()
                .map(EmpruntCalendrierMaterielResponse::emprunt).filter(EmpruntMaterielResponse::conflit).toList();
        assertThat(reservationsEnConflit).extracting(e -> e.evenement().organisateur())
                .containsExactlyInAnyOrder("Camille Martin", "Alex Bernard");
        assertThat(conflit).filteredOn(m -> m.id().equals(chaises))
                .flatExtracting(MaterielResponse::emprunts).noneMatch(EmpruntMaterielResponse::conflit);

        long aAnnuler = reservationsEnConflit.stream().filter(e -> e.evenement().organisateur().equals("Alex Bernard"))
                .findFirst().orElseThrow().id();
        service.annulerReservation(tables, aAnnuler, membre.getUsername(), false);
        assertThat(service.getHistorique(tables)).noneMatch(EmpruntMaterielResponse::conflit);
        assertThatThrownBy(() -> service.getDisponibilites(debut.plusMinutes(15), debut.plusHours(1)))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void roomOnlyEventAppearsInGeneralCalendarAcrossOccupiedDays() {
        User membre = users.save(new User("organisateur@example.org", "password"));
        Long camille = creerAdherent("Camille", "Martin", ERole.ROLE_ADMIN);
        Salle salle = salles.save(Salle.builder().nom("Salle du parc").adresse("42 rue du Parc").couleur("#123456").build());
        LocalDate jour = LocalDate.of(2027, 1, 19);
        LocalDateTime debut = jour.atTime(19, 30);
        LocalDateTime fin = jour.plusDays(2).atStartOfDay();
        var demande = new EvenementMaterielRequest("Réunion", "Ordre du jour", camille, debut, fin, List.of(), salle.getId());

        assertThat(service.creerEvenement(demande, membre.getUsername())).isEmpty();
        assertThat(emprunts.count()).isZero();
        assertThat(service.getReservationsSalle(jour, jour)).hasSize(1);
        assertThat(service.getReservationsSalle(jour.plusDays(1), jour.plusDays(1))).singleElement()
                .satisfies(reservation -> {
                    assertThat(reservation.titre()).isEqualTo("Réunion");
                    assertThat(reservation.lieu()).isEqualTo(salle.getNom());
                    assertThat(reservation.adresseSalle()).isEqualTo(salle.getAdresse());
                    assertThat(reservation.couleurSalle()).isEqualTo(salle.getCouleur());
                    assertThat(reservation.debut()).isEqualTo(debut);
                    assertThat(reservation.fin()).isEqualTo(fin);
                });
        assertThat(service.getReservationsSalle(jour.plusDays(2), jour.plusDays(2))).isEmpty();
        assertThatThrownBy(() -> service.creerEvenement(
                new EvenementMaterielRequest("Réunion", "", camille, debut, fin, List.of(), -1L), membre.getUsername()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThat(evenements.count()).isEqualTo(1);
    }

    @Test
    void photoPersistsWithMaterialAndCanBePreservedReplacedOrRemoved() throws Exception {
        Long zone = service.createZonage(new ZonageConfiguration(null, "Stock", "#123456")).id();
        var cree = service.create(new MaterielRequest("Projecteur", zone, false, 1, ImageMaterielTest.photo(1600, 900)));
        String photo = cree.image();
        assertThat(photo).startsWith("data:image/jpeg;base64,");
        assertThat(materiels.findById(cree.id()).orElseThrow().getImage()).isEqualTo(photo);
        assertThat(service.getAll().getFirst().image()).isEqualTo(photo);
        service.update(cree.id(), new MaterielRequest("Projecteur renommé", zone));
        assertThat(service.getAll().getFirst().image()).isEqualTo(photo);
        service.update(cree.id(), new MaterielRequest("Projecteur", zone, null, 1, ImageMaterielTest.photo(80, 120)));
        assertThat(service.getAll().getFirst().image()).isNotEqualTo(photo);
        assertThatThrownBy(() -> service.update(cree.id(), new MaterielRequest("Invalide", zone, null, 2, "invalide")))
                .isInstanceOf(ResponseStatusException.class);
        assertThat(service.getAll().getFirst().nom()).isEqualTo("Projecteur");
        service.update(cree.id(), new MaterielRequest("Projecteur", zone, null, 1, ""));
        assertThat(service.getAll().getFirst().image()).isNull();
        assertThat(materiels.findById(cree.id()).orElseThrow().getImage()).isNull();
    }

    @Test
    void calendarIncludesAllEventEquipmentEvenWhenSomeWasReturnedBeforeThePeriod() {
        Long zone = service.createZonage(new ZonageConfiguration(null, "Stock", "#123456")).id();
        Materiel tables = materiels.findById(service.create(new MaterielRequest("Tables", zone, false, 10)).id()).orElseThrow();
        Materiel chaises = materiels.findById(service.create(new MaterielRequest("Chaises", zone, false, 20)).id()).orElseThrow();
        LocalDateTime debut = LocalDateTime.of(2026, 12, 31, 14, 0);
        EvenementMateriel evenement = evenements.save(EvenementMateriel.builder().nom("Fête du quartier")
                .description("").organisateur("Camille").debut(debut).fin(debut.toLocalDate().plusDays(2).atStartOfDay())
                .build());
        OffsetDateTime dateEmprunt = debut.atZone(ZoneId.of("Europe/Paris")).toOffsetDateTime();
        emprunts.save(EmpruntMateriel.builder().materiel(tables).evenement(evenement).dateEmprunt(dateEmprunt)
                .dateDebut(debut.toLocalDate()).dateRetour(dateEmprunt.plusHours(1)).build());
        emprunts.save(EmpruntMateriel.builder().materiel(chaises).evenement(evenement).dateEmprunt(dateEmprunt)
                .dateDebut(debut.toLocalDate()).build());

        LocalDate jour = debut.toLocalDate().plusDays(1);
        assertThat(service.getCalendrier(jour, jour)).extracting(EmpruntCalendrierMaterielResponse::materielNom)
                .containsExactlyInAnyOrder("Tables", "Chaises");
        assertThat(service.getCalendrier(jour.plusDays(1), jour.plusDays(1))).isEmpty();
    }

    @Test
    void calendarIncludesOverlappingLoansAndReturnsButExcludesHsAndOtherPeriods() {
        Long zone = service.createZonage(new ZonageConfiguration(null, "Stock", "#123456")).id();
        Long id = service.create(new MaterielRequest("Tables", zone, false, 10)).id();
        Materiel objet = materiels.findById(id).orElseThrow();
        var enregistre = java.time.OffsetDateTime.parse("2026-10-01T12:00:00Z");
        EmpruntMateriel ancien = emprunts.save(EmpruntMateriel.builder().materiel(objet).dateEmprunt(enregistre)
                .dateDebut(LocalDate.of(2026, 10, 1)).dateFinPrevue(LocalDate.of(2026, 10, 2)).emprunteurNom("En retard").build());
        EmpruntMateriel rendu = emprunts.save(EmpruntMateriel.builder().materiel(objet).dateEmprunt(enregistre)
                .dateDebut(LocalDate.of(2026, 10, 30)).dateRetour(java.time.OffsetDateTime.parse("2026-10-31T23:00:00Z"))
                .emprunteurNom("Rendu le 1er novembre à Paris").quantite(2).quantiteRetournee(2).build());
        EmpruntMateriel futur = emprunts.save(EmpruntMateriel.builder().materiel(objet).dateEmprunt(enregistre)
                .dateDebut(LocalDate.of(2026, 12, 31)).dateFinPrevue(LocalDate.of(2027, 1, 2)).build());
        EmpruntMateriel legacy = emprunts.save(EmpruntMateriel.builder().materiel(objet)
                .dateEmprunt(java.time.OffsetDateTime.parse("2026-12-31T22:59:59Z")).build());
        emprunts.save(EmpruntMateriel.builder().materiel(objet).dateEmprunt(enregistre).horsService(true).build());
        emprunts.save(EmpruntMateriel.builder().materiel(objet).dateEmprunt(enregistre).dateDebut(LocalDate.of(2027, 1, 1)).build());
        emprunts.save(EmpruntMateriel.builder().materiel(objet).dateEmprunt(enregistre)
                .dateRetour(java.time.OffsetDateTime.parse("2026-10-31T22:59:59Z")).build());
        emprunts.save(EmpruntMateriel.builder().materiel(objet)
                .dateEmprunt(java.time.OffsetDateTime.parse("2026-12-31T23:00:00Z")).build());

        var calendrier = service.getCalendrier(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 31));
        assertThat(calendrier).extracting(e -> e.emprunt().id())
                .containsExactly(ancien.getId(), rendu.getId(), futur.getId(), legacy.getId());
        assertThat(calendrier).allSatisfy(e -> {
            assertThat(e.materielNom()).isEqualTo("Tables");
            assertThat(e.materielId()).isEqualTo(id);
            assertThat(e.zonage().nom()).isEqualTo("Stock");
        });
        assertThat(calendrier.get(1).emprunt().quantiteRetournee()).isEqualTo(2);
    }

    @Test
    void loanAndZoneChangesPersistAcrossTransactions() {
        User user = users.save(new User("member@example.org", "password"));
        ZonageConfiguration zone = service.createZonage(new ZonageConfiguration(null, "Étagère A", "#123456"));
        MaterielResponse objet = service.create(new MaterielRequest("Vidéoprojecteur", zone.id()));
        LocalDate debut = LocalDate.of(2026, 3, 29);
        LocalDate fin = LocalDate.of(2026, 3, 30);
        service.emprunter(objet.id(), user.getUsername(), null, false, 1, debut, fin);

        MaterielResponse emprunte = service.getAll().getFirst();
        assertThat(emprunte.emprunteurId()).isEqualTo(user.getId());
        assertThat(emprunte.emprunteurNom()).isEqualTo(user.getUsername());
        assertThat(emprunte.dateEmprunt()).isNotNull();
        assertThat(emprunte.emprunts().getFirst().dateDebut()).isEqualTo(debut);
        assertThat(emprunte.emprunts().getFirst().dateFinPrevue()).isEqualTo(fin);

        service.updateZonage(zone.id(), new ZonageConfiguration(null, "Réserve", "#ABCDEF"));
        assertThat(service.getAll().getFirst().zonage().nom()).isEqualTo("Réserve");
        assertThat(service.getAll().getFirst().zonage().couleur()).isEqualTo("#ABCDEF");
        assertThatThrownBy(() -> service.deleteZonage(zone.id())).isInstanceOf(ResponseStatusException.class);

        service.restituer(objet.id(), user.getUsername(), false);
        MaterielResponse retourne = service.getAll().getFirst();
        assertThat(retourne.emprunteurId()).isNull();
        assertThat(retourne.emprunteurNom()).isNull();
        assertThat(retourne.dateEmprunt()).isNull();
        assertThat(retourne.zonage().id()).isEqualTo(zone.id());
        assertThat(service.getHistorique(objet.id()).getFirst().dateDebut()).isEqualTo(debut);
        assertThat(service.getHistorique(objet.id()).getFirst().dateFinPrevue()).isEqualTo(fin);
    }

    @Test
    void reservationsCanOverlapAndDoNotConsumeImmediateStock() {
        User membre = users.save(new User("membre@example.org", "password"));
        Long zone = service.createZonage(new ZonageConfiguration(null, "Stock", "#123456")).id();
        Long id = service.create(new MaterielRequest("Projecteur", zone)).id();
        LocalDate demain = LocalDate.now(ZoneId.of("Europe/Paris")).plusDays(1);

        var premier = service.emprunter(id, membre.getUsername(), null, false, 1, demain, demain);
        Long reservationId = premier.emprunts().getFirst().id();
        assertThat(premier.quantiteDisponible()).isEqualTo(1);
        assertThat(premier.quantiteEmpruntee()).isZero();
        assertThat(premier.emprunteurId()).isNull();
        assertThatThrownBy(() -> service.restituer(id, membre.getUsername(), false,
                new RetourMaterielRequest(reservationId, 1)))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        assertThatThrownBy(() -> service.commencerReservation(id, reservationId, membre.getUsername(), false))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));

        var emprunt = service.emprunter(id, membre.getUsername());
        Long empruntId = emprunt.emprunts().stream().filter(e -> Boolean.FALSE.equals(e.reservation())).findFirst().orElseThrow().id();
        assertThat(emprunt.quantiteDisponible()).isZero();
        assertThat(emprunt.quantiteEmpruntee()).isEqualTo(1);
        assertThatThrownBy(() -> service.emprunter(id, membre.getUsername())).isInstanceOf(ResponseStatusException.class);

        var second = service.emprunter(id, membre.getUsername(), null, false, 1, demain, demain);
        assertThat(second.emprunts()).filteredOn(e -> Boolean.TRUE.equals(e.reservation())).hasSize(2);
        assertThat(second.quantiteEmpruntee()).isEqualTo(1);
        assertThat(service.restituer(id, membre.getUsername(), false).quantiteDisponible()).isEqualTo(1);
        assertThat(service.getHistorique(id)).filteredOn(e -> e.dateRetour() != null)
                .extracting(EmpruntMaterielResponse::id).containsExactly(empruntId);
    }

    @Test
    void cancellationRemainsInHistoryAndAnActualCheckoutIsRequiredForRestitution() {
        User membre = users.save(new User("membre@example.org", "password"));
        User autre = users.save(new User("autre@example.org", "password"));
        Long zone = service.createZonage(new ZonageConfiguration(null, "Stock", "#123456")).id();
        Long id = service.create(new MaterielRequest("Projecteur", zone)).id();
        LocalDate aujourdHui = LocalDate.now(ZoneId.of("Europe/Paris"));
        Materiel objet = materiels.findById(id).orElseThrow();
        Long reservationId = emprunts.save(EmpruntMateriel.builder().materiel(objet).reservation(true)
                .emprunteurId(membre.getId()).dateDebut(aujourdHui).dateFinPrevue(aujourdHui)
                .dateEmprunt(OffsetDateTime.now().minusDays(1)).build()).getId();
        Long annuleeId = service.emprunter(id, membre.getUsername(), null, false, 1, aujourdHui.plusDays(1), aujourdHui.plusDays(1))
                .emprunts().stream().filter(e -> !e.id().equals(reservationId)).findFirst().orElseThrow().id();

        assertThatThrownBy(() -> service.annulerReservation(id, annuleeId, autre.getUsername(), false))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
        assertThat(service.annulerReservation(id, annuleeId, autre.getUsername(), true).emprunts())
                .extracting(EmpruntMaterielResponse::id).containsExactly(reservationId);
        assertThat(service.getHistorique(id)).filteredOn(e -> e.id().equals(annuleeId)).singleElement().satisfies(e -> {
            assertThat(e.dateAnnulation()).isNotNull();
            assertThat(e.dateRetour()).isNull();
        });
        assertThat(service.getCalendrier(aujourdHui, aujourdHui.plusDays(1))).extracting(e -> e.emprunt().id())
                .containsExactly(reservationId);

        assertThat(service.getAll().getFirst().quantiteEmpruntee()).isZero();
        service.emprunter(id, autre.getUsername());
        assertThatThrownBy(() -> service.commencerReservation(id, reservationId, membre.getUsername(), false))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        service.restituer(id, autre.getUsername(), false);
        assertThat(service.commencerReservation(id, reservationId, membre.getUsername(), false).quantiteEmpruntee()).isEqualTo(1);
        assertThatThrownBy(() -> service.annulerReservation(id, reservationId, membre.getUsername(), false))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        assertThat(service.restituer(id, membre.getUsername(), false).quantiteDisponible()).isEqualTo(1);
    }

    @Test
    void startupMarksExistingFutureReservationsAndKeepsExistingActiveLoans() {
        Long zone = service.createZonage(new ZonageConfiguration(null, "Stock", "#123456")).id();
        Long id = service.create(new MaterielRequest("Projecteur", zone)).id();
        Materiel objet = materiels.findById(id).orElseThrow();
        LocalDate aujourdHui = LocalDate.now(ZoneId.of("Europe/Paris"));
        Long futur = emprunts.save(EmpruntMateriel.builder().materiel(objet).dateDebut(aujourdHui.plusDays(1))
                .dateEmprunt(OffsetDateTime.now()).build()).getId();
        Long enCours = emprunts.save(EmpruntMateriel.builder().materiel(objet).dateDebut(aujourdHui)
                .dateEmprunt(OffsetDateTime.now()).build()).getId();

        service.reprendreReservationsExistantes();

        assertThat(emprunts.findById(futur).orElseThrow().getReservation()).isTrue();
        assertThat(emprunts.findById(enCours).orElseThrow().getReservation()).isNull();
        assertThat(service.getAll().getFirst().quantiteEmpruntee()).isEqualTo(1);
    }

    @Test
    void historyKeepsSeveralLoansAndAnyAdminCanRecordTheReturn() {
        User admin = new User("admin@example.org", "password");
        admin.getRoles().add(ERole.ROLE_ADMIN);
        admin.getRoles().add(ERole.ROLE_MEMBRECA);
        admin = users.save(admin);
        User autre = new User("admin2@example.org", "password");
        autre.getRoles().add(ERole.ROLE_ADMIN);
        autre.getRoles().add(ERole.ROLE_MEMBRECA);
        autre = users.save(autre);
        ZonageConfiguration zone = service.createZonage(new ZonageConfiguration(null, "Stock", "#123456"));
        Long id = service.create(new MaterielRequest("Objet", zone.id())).id();
        User membreCA = new User("ca@example.org", "password");
        membreCA.getRoles().add(ERole.ROLE_MEMBRECA);
        membreCA = users.save(membreCA);
        User adminHorsCA = new User("admin-hors-ca@example.org", "password");
        adminHorsCA.getRoles().add(ERole.ROLE_ADMIN);
        users.save(adminHorsCA);
        users.save(new User("ordinary@example.org", "password"));
        assertThat(service.getMembresCA()).extracting(MembreCAMaterielResponse::id)
                .containsExactlyInAnyOrder(admin.getId(), autre.getId(), membreCA.getId());
        service.emprunter(id, admin.getUsername(), autre.getId(), true);
        service.restituer(id, admin.getUsername(), true);
        EmpruntMaterielResponse premier = service.getHistorique(id).getFirst();
        assertThat(premier.emprunteurId()).isEqualTo(autre.getId());
        assertThat(premier.enregistreParNom()).isEqualTo(admin.getUsername());
        assertThat(premier.rapporteParNom()).isEqualTo(admin.getUsername());
        assertThat(premier.dateRetour()).isAfterOrEqualTo(premier.dateEmprunt());
        service.emprunter(id, autre.getUsername(), admin.getId(), true);
        List<EmpruntMaterielResponse> journal = service.getHistorique(id);
        assertThat(journal).hasSize(2);
        assertThat(journal.getFirst().emprunteurId()).isEqualTo(admin.getId());
        assertThat(journal.getFirst().dateRetour()).isNull();
        assertThat(journal.getLast()).isEqualTo(premier);
        service.restituer(id, autre.getUsername(), true);
        service.updateHorsService(id, new HorsServiceRequest(true, "Lampe cassée"), autre.getUsername());
        assertThat(service.getAll().getFirst().horsService()).isTrue();
        users.deleteAll();
        assertThat(service.getHistorique(id)).hasSize(3);
        assertThat(service.getHistorique(id).getFirst().horsService()).isTrue();
        assertThat(service.getHistorique(id).getFirst().enregistreParNom()).isEqualTo(autre.getUsername());
        assertThat(service.getHistorique(id).get(1).dateRetour()).isNotNull();
        assertThat(service.getHistorique(id).getLast().emprunteurNom()).isEqualTo(autre.getUsername());
    }

    @Test
    void legacyOpenLoanIsAddedToHistoryExactlyOnceAndPreservedOnReturn() {
        User user = users.save(new User("legacy@example.org", "password"));
        ZonageConfiguration zone = service.createZonage(new ZonageConfiguration(null, "Stock", "#123456"));
        Long id = service.create(new MaterielRequest("Ancien objet", zone.id())).id();
        Materiel ancien = materiels.findById(id).orElseThrow();
        ancien.setEmprunteurId(user.getId());
        ancien.setEmprunteurNom("Ancien emprunteur");
        ancien.setDateEmprunt(java.time.OffsetDateTime.parse("2026-10-01T12:00:00Z"));
        materiels.save(ancien);
        assertThat(service.getHistorique(id)).hasSize(1);
        assertThat(service.getHistorique(id)).hasSize(1);
        service.restituer(id, user.getUsername(), false);
        assertThat(service.getHistorique(id)).hasSize(1);
        assertThat(service.getHistorique(id).getFirst().dateRetour()).isNotNull();
        assertThat(service.getHistorique(id).getFirst().emprunteurNom()).isEqualTo("Ancien emprunteur");
        assertThat(service.getHistorique(id).getFirst().enregistreParNom()).isNull();
    }

    @Test
    void concurrentBorrowersCannotBothBorrowTheSameObject() throws Exception {
        users.save(new User("first@example.org", "password"));
        users.save(new User("second@example.org", "password"));
        ZonageConfiguration zone = service.createZonage(new ZonageConfiguration(null, "Stock", "#123456"));
        Long id = service.create(new MaterielRequest("Objet unique", zone.id())).id();
        CountDownLatch depart = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            List<Future<Integer>> resultats = List.of(
                    executor.submit(() -> emprunterApres(depart, id, "first@example.org")),
                    executor.submit(() -> emprunterApres(depart, id, "second@example.org")));
            depart.countDown();
            assertThat(List.of(resultats.get(0).get(10, TimeUnit.SECONDS), resultats.get(1).get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
        }
        assertThat(service.getAll().getFirst().emprunteurNom()).isIn("first@example.org", "second@example.org");
        assertThat(service.getHistorique(id)).hasSize(1);
    }

    @Test
    void editsPersistAndDeletionHandlesTheLoanHistoryForeignKey() {
        User user = new User("logistique@example.org", "password");
        user.getRoles().add(ERole.ROLE_LOGISTIQUE);
        users.save(user);
        assertThat(users.findAllByRole(ERole.ROLE_LOGISTIQUE)).hasSize(1);
        ZonageConfiguration zone = service.createZonage(new ZonageConfiguration(null, "Stock", "#123456"));
        ZonageConfiguration reserve = service.createZonage(new ZonageConfiguration(null, "Réserve", "#654321"));
        Long id = service.create(new MaterielRequest("Objet", zone.id(), false)).id();
        service.emprunter(id, user.getUsername());
        service.update(id, new MaterielRequest("Nouveau nom", reserve.id()));
        MaterielResponse resultat = service.getAll().getFirst();
        assertThat(resultat.nom()).isEqualTo("Nouveau nom");
        assertThat(resultat.zonage().id()).isEqualTo(reserve.id());
        assertThat(resultat.horsService()).isFalse();
        assertThat(resultat.emprunteurId()).isEqualTo(user.getId());
        assertThatThrownBy(() -> service.delete(id)).isInstanceOf(ResponseStatusException.class);
        assertThat(service.getHistorique(id)).hasSize(1);
        service.restituer(id, user.getUsername(), false);
        service.delete(id);
        assertThat(materiels.findById(id)).isEmpty();
        assertThat(emprunts.findAllByMaterielIdOrderByDateEmpruntDescIdDesc(id)).isEmpty();
        service.deleteZonage(reserve.id());
        assertThat(zonages.findById(reserve.id())).isEmpty();
    }

    @Test
    void hsEventsPersistWithoutBorrowingAndDoNotReplaceAnOpenLoan() {
        User acteur = users.save(new User("admin-hs@example.org", "password"));
        ZonageConfiguration zone = service.createZonage(new ZonageConfiguration(null, "Stock", "#123456"));
        Long id = service.create(new MaterielRequest("Objet", zone.id())).id();
        service.updateHorsService(id, new HorsServiceRequest(true, "Lampe cassée"), acteur.getUsername());
        service.updateHorsService(id, new HorsServiceRequest(true, "Lampe cassée"), acteur.getUsername());
        assertThat(service.getHistorique(id)).hasSize(1);
        EmpruntMaterielResponse hs = service.getHistorique(id).getFirst();
        assertThat(hs.horsService()).isTrue();
        assertThat(hs.commentaire()).isEqualTo("Lampe cassée");
        assertThat(service.getAll().getFirst().probleme()).isEqualTo("Lampe cassée");
        assertThat(hs.emprunteurId()).isNull();
        assertThat(hs.emprunteurNom()).isNull();
        assertThat(hs.dateEmprunt()).isNotNull();
        assertThat(hs.dateRetour()).isNull();
        assertThat(hs.enregistreParNom()).isEqualTo(acteur.getUsername());
        assertThat(service.getAll().getFirst().emprunteurId()).isNull();

        assertThatThrownBy(() -> service.emprunter(id, acteur.getUsername())).isInstanceOf(ResponseStatusException.class);
        service.updateHorsService(id, new HorsServiceRequest(false, "Lampe remplacée"), acteur.getUsername());
        service.emprunter(id, acteur.getUsername());
        service.restituer(id, acteur.getUsername(), true);
        List<EmpruntMaterielResponse> journal = service.getHistorique(id);
        assertThat(journal).hasSize(3);
        assertThat(journal.get(1).horsService()).isFalse();
        assertThat(journal.get(1).commentaire()).isEqualTo("Lampe remplacée");
        assertThat(service.getAll().getFirst().probleme()).isNull();
        assertThat(journal.get(1).dateRetour()).isNull();
        assertThat(journal.getFirst().horsService()).isNull();
        assertThat(journal.getFirst().dateRetour()).isNotNull();
        assertThat(journal.getLast()).isEqualTo(hs);
        assertThat(service.getAll().getFirst().horsService()).isFalse();
    }

    @Test
    void quantitiesSupportParallelLoansPartialReturnsAndStockConstraints() {
        User pierre = users.save(new User("pierre@example.org", "password"));
        User marie = users.save(new User("marie@example.org", "password"));
        Long zone = service.createZonage(new ZonageConfiguration(null, "Stock", "#123456")).id();
        Long id = service.create(new MaterielRequest("Tables", zone, false, 10)).id();
        service.emprunter(id, pierre.getUsername(), null, false, 3);
        MaterielResponse stock = service.emprunter(id, marie.getUsername(), null, false, 5);
        assertThat(stock.quantiteDisponible()).isEqualTo(2);
        assertThat(stock.emprunts()).hasSize(2);
        assertThatThrownBy(() -> service.emprunter(id, pierre.getUsername(), null, false, 3)).isInstanceOf(ResponseStatusException.class);
        Long empruntPierre = stock.emprunts().stream().filter(e -> e.emprunteurId().equals(pierre.getId())).findFirst().orElseThrow().id();
        assertThatThrownBy(() -> service.restituer(id, marie.getUsername(), false, new RetourMaterielRequest(empruntPierre, 1)))
                .isInstanceOf(ResponseStatusException.class);
        stock = service.restituer(id, pierre.getUsername(), false, new RetourMaterielRequest(empruntPierre, 2));
        assertThat(stock.quantiteDisponible()).isEqualTo(4);
        EmpruntMaterielResponse partiel = service.getHistorique(id).stream().filter(e -> e.id().equals(empruntPierre)).findFirst().orElseThrow();
        assertThat(partiel.quantiteRetournee()).isEqualTo(2);
        assertThat(partiel.retours()).hasSize(1);
        assertThat(partiel.retours().getFirst().getQuantite()).isEqualTo(2);
        assertThat(partiel.dateRetour()).isNull();
        assertThatThrownBy(() -> service.restituer(id, pierre.getUsername(), false, new RetourMaterielRequest(empruntPierre, 2)))
                .isInstanceOf(ResponseStatusException.class);
        stock = service.updateHorsService(id, new HorsServiceRequest(true, "Pied cassé", 1), pierre.getUsername());
        assertThat(stock.quantiteDisponible()).isEqualTo(3);
        assertThatThrownBy(() -> service.update(id, new MaterielRequest("Tables", zone, false, 6))).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> service.updateHorsService(id, new HorsServiceRequest(true, "Panne", 5), pierre.getUsername()))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> service.emprunter(id, pierre.getUsername(), null, false, 0)).isInstanceOf(ResponseStatusException.class);
        service.restituer(id, pierre.getUsername(), false, new RetourMaterielRequest(empruntPierre, 1));
        assertThat(service.getHistorique(id).stream().filter(e -> e.id().equals(empruntPierre)).findFirst().orElseThrow().retours()).hasSize(2);
    }

    @Test
    void concurrentQuantityLoansNeverExceedStock() throws Exception {
        users.save(new User("first@example.org", "password"));
        users.save(new User("second@example.org", "password"));
        Long zone = service.createZonage(new ZonageConfiguration(null, "Stock", "#123456")).id();
        Long id = service.create(new MaterielRequest("Tables", zone, false, 10)).id();
        CountDownLatch depart = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> emprunterQuantiteApres(depart, id, "first@example.org"));
            var second = executor.submit(() -> emprunterQuantiteApres(depart, id, "second@example.org"));
            depart.countDown();
            assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS))).containsExactlyInAnyOrder(200, 409);
        }
        assertThat(service.getAll().getFirst().quantiteDisponible()).isEqualTo(4);
    }

    private int emprunterQuantiteApres(CountDownLatch depart, Long id, String username) throws Exception {
        depart.await(5, TimeUnit.SECONDS);
        try { service.emprunter(id, username, null, false, 6); return 200; }
        catch (ResponseStatusException exception) { return exception.getStatusCode().value(); }
    }

    private int emprunterApres(CountDownLatch depart, Long id, String username) throws InterruptedException {
        if (!depart.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Délai de démarrage dépassé");
        try {
            service.emprunter(id, username);
            return 200;
        } catch (ResponseStatusException exception) {
            return exception.getStatusCode().value();
        }
    }
}
