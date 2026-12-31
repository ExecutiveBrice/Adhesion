package com.wild.corp.adhesion.controllers;

import com.wild.corp.adhesion.services.MaterielServices;
import com.wild.corp.adhesion.models.resources.*;
import com.wild.corp.adhesion.repository.SectionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = MaterielController.class)
@ContextConfiguration(classes = {MaterielController.class, MaterielControllerTest.SecurityTestConfiguration.class})
class MaterielControllerTest {
    @Autowired private MockMvc mvc;
    @MockitoBean(name = "materielServices") private MaterielServices service;
    @MockitoBean(name = "sectionRepository") private SectionRepository sections;

    @Test
    void reservationActionsUseTheAuthenticatedMemberAndTheSelectedReservation() throws Exception {
        when(sections.existsByReferents_Username("admin")).thenReturn(true);
        mvc.perform(delete("/materiel/2/reservations/4").with(user("ca").roles("MEMBRECA")))
                .andExpect(status().isOk());
        mvc.perform(post("/materiel/2/reservations/4/emprunt").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk());
        mvc.perform(delete("/materiel/2/reservations/4").with(user("logistique").roles("LOGISTIQUE")))
                .andExpect(status().isForbidden());
        verify(service).annulerReservation(2L, 4L, "ca", false);
        verify(service).commencerReservation(2L, 4L, "admin", true);
        verify(service, never()).annulerReservation(2L, 4L, "logistique", false);
    }

    @Test
    void calendarUsesIsoDatesAndTheSameReadPermissionsAsMaterial() throws Exception {
        when(sections.existsByReferents_Username("gestionnaire")).thenReturn(true);
        mvc.perform(get("/materiel/calendrier").param("debut", "2026-12-01").param("fin", "2027-01-31")
                .with(user("gestionnaire").roles("USER"))).andExpect(status().isOk());
        mvc.perform(get("/materiel/calendrier").param("debut", "2026-12-01").param("fin", "2027-01-31")
                .with(user("ca").roles("MEMBRECA"))).andExpect(status().isOk());
        verify(service, times(2)).getCalendrier(java.time.LocalDate.of(2026, 12, 1), java.time.LocalDate.of(2027, 1, 31));
        mvc.perform(get("/materiel/calendrier").param("debut", "2026-12-01").param("fin", "2027-01-31")
                .with(user("ordinary").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(get("/materiel/calendrier").param("debut", "2026-12-01").param("fin", "2027-01-31"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/materiel/calendrier").param("debut", "incorrect").param("fin", "2027-01-31")
                .with(user("connected").roles("MEMBRECA"))).andExpect(status().isBadRequest());
    }

    @Test
    void deniesMaterialWithoutBoardMembershipOrASectionAssignment() throws Exception {
        mvc.perform(get("/materiel")).andExpect(status().isUnauthorized());
        when(service.estOrganisateurAutorise("member")).thenReturn(true);
        for (String role : new String[] {"USER", "BUREAU", "ENCADRANT", "COMPTABLE", "ADMIN", "LOGISTIQUE", "REFERENT"}) {
            mvc.perform(get("/materiel").with(user("member").roles(role))).andExpect(status().isForbidden());
            mvc.perform(get("/materiel/zonages").with(user("member").roles(role))).andExpect(status().isForbidden());
            mvc.perform(get("/materiel/2/historique").with(user("member").roles(role))).andExpect(status().isForbidden());
            mvc.perform(get("/materiel/evenements/organisateurs").with(user("member").roles(role)))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/materiel/evenements").contentType(MediaType.APPLICATION_JSON)
                    .content("{}").with(user("member").roles(role))).andExpect(status().isForbidden());
            mvc.perform(post("/materiel").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"nom\":\"Objet\",\"zonageId\":1}").with(user("member").roles(role)))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/materiel/2/retour").with(user("member").roles(role))).andExpect(status().isForbidden());
        }
        verifyNoInteractions(service);
    }

    @Test
    void sectionManagersCanReadMaterialAndZonesWhileWritesStillRequireTheirOwnPermissions() throws Exception {
        var manager = user("gestionnaire").roles("USER");
        when(sections.existsByReferents_Username("gestionnaire")).thenReturn(true);
        mvc.perform(get("/materiel").with(manager)).andExpect(status().isOk());
        mvc.perform(get("/materiel/zonages").with(manager)).andExpect(status().isOk());
        mvc.perform(post("/materiel").contentType(MediaType.APPLICATION_JSON)
                .content("{\"nom\":\"Objet\",\"zonageId\":1}").with(manager)).andExpect(status().isForbidden());
        mvc.perform(post("/materiel/evenements").contentType(MediaType.APPLICATION_JSON)
                .content("{}").with(manager)).andExpect(status().isForbidden());
        when(sections.existsByReferents_Username("gestionnaire")).thenReturn(false);
        mvc.perform(get("/materiel").with(manager)).andExpect(status().isForbidden());
    }

    @Test
    void eventCreationUsesTheAuthenticatedActorAndLocalTimes() throws Exception {
        when(sections.existsByReferents_Username("connected")).thenReturn(true);
        when(service.estOrganisateurAutorise("connected")).thenReturn(true);
        for (String role : new String[] {"MEMBRECA", "ADMIN", "LOGISTIQUE", "REFERENT"}) {
            mvc.perform(get("/materiel").with(user("connected").roles(role))).andExpect(status().isOk());
            mvc.perform(get("/materiel/zonages").with(user("connected").roles(role))).andExpect(status().isOk());
            mvc.perform(get("/materiel/calendrier").param("debut", "2026-03-29").param("fin", "2026-03-29")
                    .with(user("connected").roles(role))).andExpect(status().isOk());
            mvc.perform(get("/materiel/disponibilites").param("debut", "2026-03-29T11:30").param("fin", "2026-03-29T12:00")
                    .with(user("connected").roles(role))).andExpect(status().isOk());
            mvc.perform(get("/materiel/evenements/organisateurs").with(user("connected").roles(role)))
                    .andExpect(status().isOk());
            mvc.perform(post("/materiel/evenements").contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"nom":"Projection","organisateurId":7,"debut":"2026-03-29T11:30",
                             "fin":"2026-03-29T12:00","materiels":[{"materielId":2,"quantite":3}],"salleId":5,"username":"other"}
                            """)
                    .with(user("connected").roles(role))).andExpect(status().isCreated());
        }
        verify(service, times(4)).creerEvenement(new EvenementMaterielRequest("Projection", null, 7L,
                java.time.LocalDateTime.parse("2026-03-29T11:30"), java.time.LocalDateTime.parse("2026-03-29T12:00"),
                java.util.List.of(new EvenementMaterielRequest.Reservation(2L, 3)), 5L), "connected");
        mvc.perform(post("/materiel/2/emprunt").with(user("connected").roles("MEMBRECA")))
                .andExpect(status().isNotFound());
    }

    @Test
    void caCannotCreateMaterialOrConfigureZones() throws Exception {
        mvc.perform(post("/materiel").contentType(MediaType.APPLICATION_JSON)
                .content("{\"nom\":\"Objet\",\"zonageId\":1}").with(user("ca").roles("MEMBRECA")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/materiel/zonages").contentType(MediaType.APPLICATION_JSON)
                .content("{\"nom\":\"Zone\",\"couleur\":\"#123456\"}").with(user("ca").roles("MEMBRECA")))
                .andExpect(status().isForbidden());
        mvc.perform(put("/materiel/zonages/1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"nom\":\"Zone\",\"couleur\":\"#123456\"}").with(user("ca").roles("MEMBRECA")))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/materiel/zonages/1").with(user("ca").roles("MEMBRECA")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void adminCanCreateAndConfigure() throws Exception {
        when(sections.existsByReferents_Username("admin")).thenReturn(true);
        mvc.perform(post("/materiel").contentType(MediaType.APPLICATION_JSON)
                .content("{\"nom\":\"Objet\",\"zonageId\":1}").with(user("admin").roles("ADMIN")))
                .andExpect(status().isCreated());
        mvc.perform(post("/materiel/zonages").contentType(MediaType.APPLICATION_JSON)
                .content("{\"nom\":\"Zone\",\"couleur\":\"#123456\"}").with(user("admin").roles("ADMIN")))
                .andExpect(status().isCreated());
        mvc.perform(put("/materiel/zonages/1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"nom\":\"Zone\",\"couleur\":\"#123456\"}").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk());
        mvc.perform(delete("/materiel/zonages/1").with(user("admin").roles("ADMIN")))
                .andExpect(status().isNoContent());
        verify(service).create(new MaterielRequest("Objet", 1L));
        verify(service).createZonage(new ZonageConfiguration(null, "Zone", "#123456"));
        verify(service).updateZonage(1L, new ZonageConfiguration(null, "Zone", "#123456"));
        verify(service).deleteZonage(1L);
    }

    @Test
    void returnsUseAuthenticatedIdentityAndServerGrantedAdminRole() throws Exception {
        when(sections.existsByReferents_Username("admin")).thenReturn(true);
        mvc.perform(post("/materiel/2/retour").with(user("ca").roles("MEMBRECA"))).andExpect(status().isOk());
        mvc.perform(post("/materiel/2/retour").with(user("admin").roles("ADMIN"))).andExpect(status().isOk());
        mvc.perform(post("/materiel/2/retour").with(user("secretaire").roles("SECRETAIRE"))).andExpect(status().isForbidden());
        mvc.perform(get("/materiel/2/historique").with(user("secretaire").roles("SECRETAIRE"))).andExpect(status().isForbidden());
        verify(service).restituer(2L, "ca", false, null);
        verify(service).restituer(2L, "admin", true, null);
    }

    @Test
    void conflictIncludesAUsefulMessageForTheUi() throws Exception {
        when(service.estOrganisateurAutorise("ca")).thenReturn(true);
        when(service.creerEvenement(any(), eq("ca")))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT, "Ce matériel est déjà emprunté"));
        mvc.perform(post("/materiel/evenements").contentType(MediaType.APPLICATION_JSON)
                .content("{}").with(user("ca").roles("MEMBRECA")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value("Ce matériel est déjà emprunté"));
    }

    @Test
    void onlyAdminsCanChooseACaMemberOrChangeHsAndCaCanReadHistory() throws Exception {
        when(sections.existsByReferents_Username("admin")).thenReturn(true);
        mvc.perform(get("/materiel/membres-ca").with(user("ca").roles("MEMBRECA")))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/materiel/2/hors-service").contentType(MediaType.APPLICATION_JSON)
                .content("{\"horsService\":true,\"commentaire\":\"Lampe cassée\"}").with(user("ca").roles("MEMBRECA")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/materiel/2/historique").with(user("member").roles("USER")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/materiel/2/historique").with(user("ca").roles("MEMBRECA")))
                .andExpect(status().isOk());
        mvc.perform(get("/materiel/membres-ca").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk());
        mvc.perform(patch("/materiel/2/hors-service").contentType(MediaType.APPLICATION_JSON)
                .content("{\"horsService\":true,\"commentaire\":\"Lampe cassée\"}").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk());
        verify(service).getHistorique(2L);
        verify(service).getMembresCA();
        verify(service).updateHorsService(2L, new HorsServiceRequest(true, "Lampe cassée"), "admin");
    }

    @Test
    void quantitiesAndSelectedLoanAreForwardedToTheService() throws Exception {
        mvc.perform(post("/materiel/2/retour").contentType(MediaType.APPLICATION_JSON)
                .content("{\"empruntId\":15,\"quantite\":2}").with(user("ca").roles("MEMBRECA")))
                .andExpect(status().isOk());
        verify(service).restituer(2L, "ca", false, new RetourMaterielRequest(15L, 2));
    }

    @Test
    void logisticsCanManageMaterialAndZonesButCannotManageLoans() throws Exception {
        when(sections.existsByReferents_Username("logistique")).thenReturn(true);
        mvc.perform(get("/materiel").with(user("logistique").roles("LOGISTIQUE"))).andExpect(status().isOk());
        mvc.perform(get("/materiel/zonages").with(user("logistique").roles("LOGISTIQUE"))).andExpect(status().isOk());
        mvc.perform(get("/materiel/2/historique").with(user("logistique").roles("LOGISTIQUE"))).andExpect(status().isOk());
        mvc.perform(post("/materiel").contentType(MediaType.APPLICATION_JSON)
                .content("{\"nom\":\"Objet\",\"zonageId\":1}").with(user("logistique").roles("LOGISTIQUE")))
                .andExpect(status().isCreated());
        mvc.perform(put("/materiel/2").contentType(MediaType.APPLICATION_JSON)
                .content("{\"nom\":\"Nouveau nom\",\"zonageId\":3}").with(user("logistique").roles("LOGISTIQUE")))
                .andExpect(status().isOk());
        mvc.perform(delete("/materiel/2").with(user("logistique").roles("LOGISTIQUE"))).andExpect(status().isNoContent());
        mvc.perform(post("/materiel/2/retour").with(user("logistique").roles("LOGISTIQUE"))).andExpect(status().isForbidden());
        mvc.perform(patch("/materiel/2/hors-service").contentType(MediaType.APPLICATION_JSON)
                .content("{\"horsService\":true,\"commentaire\":\"Lampe cassée\"}").with(user("logistique").roles("LOGISTIQUE"))).andExpect(status().isForbidden());
        mvc.perform(post("/materiel/zonages").contentType(MediaType.APPLICATION_JSON)
                .content("{\"nom\":\"Zone\",\"couleur\":\"#123456\"}").with(user("logistique").roles("LOGISTIQUE")))
                .andExpect(status().isCreated());
        mvc.perform(put("/materiel/zonages/1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"nom\":\"Réserve\",\"couleur\":\"#654321\"}").with(user("logistique").roles("LOGISTIQUE")))
                .andExpect(status().isOk());
        mvc.perform(delete("/materiel/zonages/1").with(user("logistique").roles("LOGISTIQUE")))
                .andExpect(status().isNoContent());
        verify(service).create(new MaterielRequest("Objet", 1L));
        verify(service).update(2L, new MaterielRequest("Nouveau nom", 3L));
        verify(service).delete(2L);
        verify(service).createZonage(new ZonageConfiguration(null, "Zone", "#123456"));
        verify(service).updateZonage(1L, new ZonageConfiguration(null, "Réserve", "#654321"));
        verify(service).deleteZonage(1L);
    }

    @Test
    void logisticsCannotDeleteAZoneContainingMaterial() throws Exception {
        when(sections.existsByReferents_Username("logistique")).thenReturn(true);
        doThrow(new ResponseStatusException(HttpStatus.CONFLICT, "Ce zonage contient du matériel et ne peut pas être supprimé"))
                .when(service).deleteZonage(1L);
        mvc.perform(delete("/materiel/zonages/1").with(user("logistique").roles("LOGISTIQUE")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Ce zonage contient du matériel et ne peut pas être supprimé"));
    }

    @Test
    void onlyAdminAndLogisticsCanEditOrDelete() throws Exception {
        when(sections.existsByReferents_Username("member")).thenReturn(true);
        when(sections.existsByReferents_Username("admin")).thenReturn(true);
        for (String role : new String[] {"USER", "MEMBRECA", "BUREAU", "SECRETAIRE", "ENCADRANT", "COMPTABLE"}) {
            mvc.perform(put("/materiel/2").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"nom\":\"Objet\",\"zonageId\":1}").with(user("member").roles(role)))
                    .andExpect(status().isForbidden());
            mvc.perform(delete("/materiel/2").with(user("member").roles(role))).andExpect(status().isForbidden());
        }
        verifyNoInteractions(service);
        mvc.perform(put("/materiel/2").contentType(MediaType.APPLICATION_JSON)
                .content("{\"nom\":\"Objet\",\"zonageId\":1}").with(user("admin").roles("ADMIN"))).andExpect(status().isOk());
        mvc.perform(delete("/materiel/2").with(user("admin").roles("ADMIN"))).andExpect(status().isNoContent());
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EnableWebSecurity
    @EnableMethodSecurity
    static class SecurityTestConfiguration {
        @Bean
        SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
            return http.csrf(csrf -> csrf.disable())
                    .authorizeHttpRequests(authorize -> authorize.anyRequest().authenticated())
                    .httpBasic(Customizer.withDefaults()).build();
        }
    }
}
