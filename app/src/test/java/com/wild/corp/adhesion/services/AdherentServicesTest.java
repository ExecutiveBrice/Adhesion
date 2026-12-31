package com.wild.corp.adhesion.services;

import com.wild.corp.adhesion.models.Accord;
import com.wild.corp.adhesion.models.Activite;
import com.wild.corp.adhesion.models.ActiviteNm1;
import com.wild.corp.adhesion.models.Adherent;
import com.wild.corp.adhesion.models.ERole;
import com.wild.corp.adhesion.models.Adhesion;
import com.wild.corp.adhesion.models.User;
import com.wild.corp.adhesion.models.UserLite;
import com.wild.corp.adhesion.models.Tribu;
import com.wild.corp.adhesion.models.resources.AdherentExport;
import com.wild.corp.adhesion.models.resources.AdherentLite;
import com.wild.corp.adhesion.models.resources.Groupe;
import com.wild.corp.adhesion.models.resources.Horaire;
import com.wild.corp.adhesion.repository.AdherentRepository;
import com.wild.corp.adhesion.repository.SectionRepository;
import org.springframework.web.server.ResponseStatusException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.wild.corp.adhesion.utils.Status.VALIDEE;
import static com.wild.corp.adhesion.utils.Status.ANNULEE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.ArgumentMatchers.any;

class AdherentServicesTest {

    private final AdherentServices adherentServices = new AdherentServices();

    @Test
    void includesAssignedRolesInPaginatedAdherentList() {
        Adherent existing = existingAdherent();
        existing.getUser().setRoles(Set.of(ERole.ROLE_USER, ERole.ROLE_BUREAU, ERole.ROLE_COMPTABLE));
        AdherentRepository repository = mock(AdherentRepository.class);
        when(repository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(existing)));
        ReflectionTestUtils.setField(adherentServices, "adherentRepository", repository);
        ReflectionTestUtils.setField(adherentServices, "sectionRepository",
                mock(com.wild.corp.adhesion.repository.SectionRepository.class));

        var page = adherentServices.getPage("", "", "", PageRequest.of(0, 10), Set.of());

        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent().get(0).getRoles())
                .containsExactlyInAnyOrder(ERole.ROLE_USER, ERole.ROLE_BUREAU, ERole.ROLE_COMPTABLE);
    }

    @Test
    void selectsMailRecipientsByEnumRoleWithoutReadingAnActivityId() {
        AdherentRepository repository = mock(AdherentRepository.class);
        when(repository.findByUserRole(ERole.ROLE_ENCADRANT)).thenReturn(List.of(existingAdherent()));
        ReflectionTestUtils.setField(adherentServices, "adherentRepository", repository);
        ActiviteServices activites = mock(ActiviteServices.class);
        ReflectionTestUtils.setField(adherentServices, "activiteServices", activites);

        Horaire selection = new Horaire();
        selection.setChecked(true);
        selection.setRole("ROLE_ENCADRANT");
        Groupe groupe = new Groupe();
        groupe.setNom("role");
        groupe.setNm1(false);
        groupe.setChecked(false);
        groupe.setHoraires(List.of(selection));
        List<String> recipients = new ArrayList<>();

        adherentServices.findByGroup(List.of(groupe), recipients);

        assertThat(recipients).containsExactly("alice@example.test");
        verifyNoInteractions(activites);
    }

    @Test
    void allowsASectionManagerToEditAnyProfileWithoutSigningForTheMember() {
        authenticateAs("USER");
        Adherent existing = existingAdherent();
        AdherentRepository repository = repositoryFor(existing);
        SectionRepository sections = mock(SectionRepository.class);
        ReflectionTestUtils.setField(adherentServices, "sectionRepository", sections);
        when(sections.existsByReferents_Username("actor@example.test")).thenReturn(true);
        var actor = SecurityContextHolder.getContext().getAuthentication();
        AdherentLite update = emailUpdate("alice@example.test");
        update.setAccords(List.of(new Accord()));

        existing.getAdhesions().add(new Adhesion());
        boolean profileOnly = adherentServices.prepareProfileUpdate(actor, update);
        AdherentLite saved = adherentServices.update(update, profileOnly);

        assertThat(saved.getAdhesions()).isEmpty();
        assertThat(update.getAccords()).isNull();
        assertThat(existing.getNom()).isEqualTo("DUPONT");
        assertThat(existing.getAccords()).isEmpty();
        verify(repository).save(existing);
    }

    @Test
    void limitsAnUnassignedUserToTheirHousehold() {
        authenticateAs("USER");
        AdherentRepository repository = repositoryFor(existingAdherent());
        ReflectionTestUtils.setField(adherentServices, "sectionRepository", mock(SectionRepository.class));
        var actor = SecurityContextHolder.getContext().getAuthentication();
        AdherentLite update = emailUpdate("alice@example.test");

        assertThatThrownBy(() -> adherentServices.prepareProfileUpdate(actor, update))
                .isInstanceOf(AccessDeniedException.class);

        when(repository.existsByIdAndTribu_Adherents_User_Username(42L, "actor@example.test")).thenReturn(true);
        adherentServices.prepareProfileUpdate(actor, update);
        assertThat(update.getAccords()).isEmpty();
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @ValueSource(strings = {"USER", "MEMBRECA", "MODERATOR", "BUREAU", "ENCADRANT", "REFERENT_ACTIVITE", "COMPTABLE", "SECRETAIRE"})
    void refusesEmailChangesByOtherRolesBeforeChangingPersonalData(String role) {
        authenticateAs(role);
        Adherent existing = existingAdherent();
        AdherentRepository repository = repositoryFor(existing);

        assertThatThrownBy(() -> adherentServices.update(emailUpdate("new@example.test"), false))
                .isInstanceOf(AccessDeniedException.class);

        assertThat(existing.getUser().getUsername()).isEqualTo("alice@example.test");
        assertThat(existing.getNom()).isEqualTo("MARTIN");
        verify(repository, never()).save(any());
    }

    @Test
    void refusesEmailChangesWithoutAuthentication() {
        repositoryFor(existingAdherent());
        assertThatThrownBy(() -> adherentServices.update(emailUpdate("new@example.test"), false))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void allowsEmailChangesByAnAdministrator() {
        authenticateAs("ADMIN");
        Adherent existing = existingAdherent();
        AdherentRepository repository = repositoryFor(existing);

        adherentServices.update(emailUpdate(" NEW@Example.Test "), false);

        assertThat(existing.getUser().getUsername()).isEqualTo("new@example.test");
        verify(repository).save(existing);
    }

    @ParameterizedTest
    @ValueSource(strings = {"alice@example.test", " ALICE@EXAMPLE.TEST "})
    void allowsAnOrdinaryUserToUpdateOtherFieldsWithoutChangingEmail(String email) {
        authenticateAs("USER");
        Adherent existing = existingAdherent();
        repositoryFor(existing);

        adherentServices.update(emailUpdate(email), false);

        assertThat(existing.getUser().getUsername()).isEqualTo("alice@example.test");
        assertThat(existing.getNom()).isEqualTo("DUPONT");
    }

    @Test
    void preservesEmailWhenUserIsOmittedFromTheUpdate() {
        authenticateAs("USER");
        Adherent existing = existingAdherent();
        repositoryFor(existing);
        AdherentLite update = emailUpdate("unused@example.test");
        update.setUser(null);

        adherentServices.update(update, false);

        assertThat(existing.getUser().getUsername()).isEqualTo("alice@example.test");
    }

    private void authenticateAs(String role) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "actor@example.test", null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    private Adherent existingAdherent() {
        Adherent existing = new Adherent();
        existing.setId(42L);
        existing.setNom("MARTIN");
        existing.setPrenom("Alice");
        existing.setUser(new User("alice@example.test", "unused"));
        existing.setTribu(new Tribu(UUID.randomUUID()));
        return existing;
    }

    private AdherentRepository repositoryFor(Adherent existing) {
        AdherentRepository repository = mock(AdherentRepository.class);
        when(repository.findById(existing.getId())).thenReturn(Optional.of(existing));
        when(repository.save(existing)).thenReturn(existing);
        ReflectionTestUtils.setField(adherentServices, "adherentRepository", repository);
        AdhesionServices adhesions = mock(AdhesionServices.class);
        when(adhesions.reduceAdhesions(any())).thenReturn(Set.of());
        ReflectionTestUtils.setField(adherentServices, "adhesionServices", adhesions);
        return repository;
    }

    private AdherentLite emailUpdate(String email) {
        AdherentLite update = new AdherentLite();
        update.setId(42L);
        update.setNom("Dupont");
        update.setPrenom("Alice");
        UserLite user = new UserLite();
        user.setUsername(email);
        update.setUser(user);
        return update;
    }

    @Test
    void updatesTheStateAndDateOfExistingAccords() {
        Accord accordEnBase = new Accord();
        accordEnBase.setId(41L);
        accordEnBase.setEtat(true);

        Adherent adherentEnBase = new Adherent();
        adherentEnBase.setAccords(List.of(accordEnBase));

        Accord accordFront = new Accord();
        accordFront.setId(41L);
        accordFront.setEtat(false);
        accordFront.setDatePassage(LocalDate.of(2026, 8, 25));
        AdherentLite adherentFront = new AdherentLite();
        adherentFront.setAccords(List.of(accordFront));

        adherentServices.updateAccords(adherentFront, adherentEnBase);

        assertThat(accordEnBase.getEtat()).isFalse();
        assertThat(accordEnBase.getDatePassage()).isEqualTo(LocalDate.of(2026, 8, 25));
    }

    @Test
    void restoresMissingStandardAccordsOnSaveUsingCanonicalDefinitions() {
        Adherent existing = existingAdherent();
        repositoryFor(existing);
        AccordServices accords = mock(AccordServices.class);
        ReflectionTestUtils.setField(adherentServices, "accordServices", accords);
        for (String nom : List.of("RGPD", "DroitImage")) {
            Accord canonical = new Accord(nom, "Titre officiel", "Oui", "Non", true, "Texte officiel");
            canonical.setAdherent(existing);
            when(accords.createAccord(nom, existing, null)).thenReturn(canonical);
        }
        AdherentLite update = completeUpdate();
        Accord rgpd = new Accord();
        rgpd.setNom("RGPD");
        rgpd.setEtat(true);
        rgpd.setText("Texte modifié côté client");
        Accord image = new Accord();
        image.setNom("DroitImage");
        image.setEtat(false);
        update.setAccords(List.of(rgpd, image));

        adherentServices.update(update, false);
        // Replaying a form without IDs must not create duplicates or replace validated choices.
        image.setEtat(true);
        adherentServices.update(update, false);

        assertThat(existing.getAccords()).hasSize(2).allSatisfy(accord -> {
            assertThat(accord.getText()).isEqualTo("Texte officiel");
            assertThat(accord.getDatePassage()).isEqualTo(LocalDate.now());
            assertThat(accord.getAdherent()).isSameAs(existing);
        });
        assertThat(existing.getAccords().get(1).getEtat()).isFalse();
        assertThat(existing.getCompletAdhesion()).isTrue();
        verify(accords).createAccord("RGPD", existing, null);
        verify(accords).createAccord("DroitImage", existing, null);
    }

    @Test
    void restoresOnlyTheMissingAccordAndPreservesExistingConsent() {
        Adherent existing = existingAdherent();
        Accord image = new Accord();
        image.setId(8L);
        image.setNom("DroitImage");
        image.setEtat(false);
        image.setDatePassage(LocalDate.of(2026, 1, 1));
        existing.getAccords().add(image);
        AccordServices accords = mock(AccordServices.class);
        ReflectionTestUtils.setField(adherentServices, "accordServices", accords);
        when(accords.createAccord("RGPD", existing, null)).thenReturn(new Accord());
        AdherentLite update = new AdherentLite();
        Accord rgpd = new Accord();
        rgpd.setNom("RGPD");
        rgpd.setEtat(true);
        update.setAccords(List.of(image, rgpd));

        adherentServices.updateAccords(update, existing);

        assertThat(existing.getAccords()).hasSize(2);
        assertThat(image.getEtat()).isFalse();
        assertThat(image.getDatePassage()).isEqualTo(LocalDate.of(2026, 1, 1));
        verify(accords, never()).createAccord("DroitImage", existing, null);
    }

    @Test
    void ignoresUnknownAccordsAndIdsBelongingToAnotherMember() {
        Adherent existing = existingAdherent();
        Accord unknown = new Accord();
        unknown.setNom("Inconnu");
        unknown.setEtat(true);
        Accord foreign = new Accord();
        foreign.setId(99L);
        foreign.setNom("RGPD");
        foreign.setEtat(true);
        AdherentLite update = new AdherentLite();
        update.setAccords(List.of(unknown, foreign));

        adherentServices.updateAccords(update, existing);

        assertThat(existing.getAccords()).isEmpty();
    }

    @Test
    void requiresBothAccordsToBeSavedBeforeTheMemberIsComplete() {
        Adherent existing = existingAdherent();
        repositoryFor(existing);
        Accord rgpd = new Accord("RGPD", "", "", "", false, "");
        rgpd.setId(1L);
        Accord image = new Accord("DroitImage", "", "", "", true, "");
        image.setId(2L);
        image.setEtat(false);
        existing.getAccords().addAll(List.of(rgpd, image));
        existing.setGenre("Féminin");
        existing.setNaissance(LocalDate.of(2000, 1, 1));
        existing.setLieuNaissance("44");
        existing.setAdresse("1 rue des Fleurs");
        existing.setTelephone("0600000000");

        adherentServices.isComplet(existing);
        assertThat(existing.getCompletAdhesion()).isFalse();
        rgpd.setDatePassage(LocalDate.now());
        adherentServices.isComplet(existing);
        assertThat(existing.getCompletAdhesion()).isFalse();

        AdherentLite update = completeUpdate();
        update.setAccords(List.of(rgpd, image));
        adherentServices.update(update, false);
        assertThat(existing.getCompletAdhesion()).isTrue();
        assertThat(image.getEtat()).isFalse();
    }

    private AdherentLite completeUpdate() {
        AdherentLite update = emailUpdate("alice@example.test");
        update.setGenre("Féminin");
        update.setNaissance(LocalDate.of(2000, 1, 1));
        update.setLieuNaissance("44");
        update.setAdresse("1 rue des Fleurs");
        update.setTelephone("0600000000");
        return update;
    }

    @Test
    void ignoresAnIncompleteAccordWhenCheckingWhetherAnAdherentIsComplete() {
        Adherent adherent = new Adherent();
        adherent.setNom("MARTIN");
        adherent.setPrenom("Alice");
        adherent.setGenre("Féminin");
        adherent.setNaissance(LocalDate.of(2000, 1, 1));
        adherent.setLieuNaissance("44");
        adherent.setAdresse("1 rue des Fleurs");
        adherent.setTelephone("0600000000");

        Accord accordSansNom = new Accord();
        Accord rgpd = new Accord();
        rgpd.setNom("RGPD");
        rgpd.setEtat(true);
        rgpd.setDatePassage(LocalDate.now());
        Accord droitImage = new Accord();
        droitImage.setNom("DroitImage");
        droitImage.setEtat(true);
        droitImage.setDatePassage(LocalDate.now());
        adherent.setAccords(List.of(accordSansNom, rgpd, droitImage));

        adherentServices.isComplet(adherent);

        assertThat(adherent.getCompletAdhesion()).isTrue();
    }

    @Test
    void refusesToCreateAnAdherentWithoutATribu() {
        assertThatThrownBy(() -> adherentServices.saveNewAdherent(new AdherentLite()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Tribu obligatoire");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void createsDistinctConnectionAccountsWithoutEmail(String email) {
        AdherentLite input = newAdherentInput(email);
        prepareNewAdherent(input);

        Adherent first = adherentServices.saveNewAdherent(input);
        Adherent second = adherentServices.saveNewAdherent(input);

        assertThat(first.getUser()).isNotNull();
        assertThat(first.getUser().getUsername()).startsWith("adherent-").endsWith("@sans-email.invalid");
        assertThat(second.getUser().getUsername()).isNotEqualTo(first.getUser().getUsername());
        assertThat(first.getTribu().getUuid()).isEqualTo(input.getTribuId());
    }

    @Test
    void preservesAnEmailProvidedAtCreation() {
        AdherentLite input = newAdherentInput(" ALICE@EXAMPLE.TEST ");
        prepareNewAdherent(input);

        Adherent created = adherentServices.saveNewAdherent(input);

        assertThat(created.getUser().getUsername()).isEqualTo("alice@example.test");
    }

    private AdherentLite newAdherentInput(String email) {
        AdherentLite input = new AdherentLite();
        input.setTribuId(UUID.randomUUID());
        input.setAccords(List.of());
        if (email != null) {
            UserLite user = new UserLite();
            user.setUsername(email);
            input.setUser(user);
        }
        return input;
    }

    private void prepareNewAdherent(AdherentLite input) {
        TribuServices tribes = mock(TribuServices.class);
        when(tribes.getTribuByUuid(input.getTribuId())).thenReturn(new Tribu(input.getTribuId()));
        ReflectionTestUtils.setField(adherentServices, "tribuServices", tribes);
        UserServices users = mock(UserServices.class);
        when(users.addNewUser(any(), any())).thenAnswer(invocation ->
                new User(invocation.getArgument(0), invocation.getArgument(1)));
        ReflectionTestUtils.setField(adherentServices, "userServices", users);
        AdherentRepository repository = mock(AdherentRepository.class);
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        ReflectionTestUtils.setField(adherentServices, "adherentRepository", repository);
    }

    @Test
    void includesPreviousSeasonActivitiesInTheExport() {
        Activite activite = new Activite();
        activite.setNom("Danse");

        Adhesion adhesion = new Adhesion();
        adhesion.setActivite(activite);
        adhesion.setStatutActuel(VALIDEE.label);

        ActiviteNm1 yoga = new ActiviteNm1();
        yoga.setNom("Yoga");
        yoga.setHoraire("Majeur");
        ActiviteNm1 natation = new ActiviteNm1();
        natation.setNom("Natation");
        natation.setHoraire("Mineur");

        User user = new User();
        user.setUsername("alice@example.test");
        Adherent adherent = new Adherent();
        adherent.setId(1L);
        adherent.setPrenom("Alice");
        adherent.setNom("Martin");
        adherent.setMineur(false);
        adherent.setTelephone("0600000000");
        adherent.setUser(user);
        adherent.setAdhesions(new HashSet<>(List.of(adhesion)));
        adherent.setActivitesNm1(new ArrayList<>(List.of(yoga, natation)));

        AdherentRepository repository = mock(AdherentRepository.class);
        when(repository.findAll()).thenReturn(List.of(adherent));
        ReflectionTestUtils.setField(adherentServices, "adherentRepository", repository);

        List<AdherentExport> exports = adherentServices.getAllExportFlat();

        assertThat(exports).singleElement().satisfies(export -> {
            assertThat(export.getActivite1()).isEqualTo("Danse");
            assertThat(export.getStatutAdhesion1()).isEqualTo("Validée");
            assertThat(export.getTelephone()).isEqualTo("0600000000");
            assertThat(export.getActivitesNm1()).isEqualTo("Yoga Majeur, Natation Mineur");
        });
    }

    @Test
    void includesAdherentsWithCancelledOrNoAdhesionInTheExport() {
        Activite activite = new Activite();
        activite.setNom("Basket");

        Adhesion adhesionAnnulee = new Adhesion();
        adhesionAnnulee.setActivite(activite);
        adhesionAnnulee.setStatutActuel(ANNULEE.label);

        User user = new User();
        user.setUsername("bob@example.test");
        Adherent adherentAvecAdhesionAnnulee = new Adherent();
        adherentAvecAdhesionAnnulee.setId(1L);
        adherentAvecAdhesionAnnulee.setPrenom("Bob");
        adherentAvecAdhesionAnnulee.setNom("Dupont");
        adherentAvecAdhesionAnnulee.setMineur(false);
        adherentAvecAdhesionAnnulee.setUser(user);
        adherentAvecAdhesionAnnulee.setAdhesions(new HashSet<>(List.of(adhesionAnnulee)));

        Adherent adherentSansAdhesion = new Adherent();
        adherentSansAdhesion.setId(2L);
        adherentSansAdhesion.setPrenom("Chloé");
        adherentSansAdhesion.setNom("Martin");
        adherentSansAdhesion.setMineur(false);
        adherentSansAdhesion.setUser(user);

        AdherentRepository repository = mock(AdherentRepository.class);
        when(repository.findAll()).thenReturn(List.of(adherentAvecAdhesionAnnulee, adherentSansAdhesion));
        ReflectionTestUtils.setField(adherentServices, "adherentRepository", repository);

        List<AdherentExport> exports = adherentServices.getAllExportFlat();

        assertThat(exports).hasSize(2);
        assertThat(exports).filteredOn(export -> export.getId().equals(1L)).singleElement().satisfies(export -> {
            assertThat(export.getActivite1()).isEqualTo("Basket");
            assertThat(export.getStatutAdhesion1()).isEqualTo("Annulée");
        });
        assertThat(exports).filteredOn(export -> export.getId().equals(2L)).singleElement().satisfies(export -> {
            assertThat(export.getActivite1()).isNull();
            assertThat(export.getStatutAdhesion1()).isNull();
        });
    }
}
