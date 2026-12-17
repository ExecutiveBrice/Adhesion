package com.wild.corp.adhesion.controllers;

import com.wild.corp.adhesion.models.ESeance;
import com.wild.corp.adhesion.models.resources.ActiviteCalendrierResponse;
import com.wild.corp.adhesion.models.resources.SalleConfiguration;
import com.wild.corp.adhesion.models.resources.SeanceCalendrierExterneResponse;
import com.wild.corp.adhesion.security.WebSecurityConfig;
import com.wild.corp.adhesion.security.jwt.AuthEntryPointJwt;
import com.wild.corp.adhesion.security.jwt.JwtUtils;
import com.wild.corp.adhesion.services.ActiviteServices;
import com.wild.corp.adhesion.services.GoogleAgendaServices;
import com.wild.corp.adhesion.services.MaterielServices;
import com.wild.corp.adhesion.services.SalleConfigurationServices;
import com.wild.corp.adhesion.services.SeanceServices;
import com.wild.corp.adhesion.services.UserDetailsService;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {CalendrierExterneController.class, ActiviteController.class})
@ContextConfiguration(classes = {CalendrierExterneController.class, ActiviteController.class,
        WebSecurityConfig.class, AuthEntryPointJwt.class})
@TestPropertySource(properties = "adhesion.security.calendrier.api-key=test-calendar-key")
class CalendrierExterneControllerTest {

    private static final String PATH = "/externe/v1/seances";
    private static final String KEY = "test-calendar-key";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SeanceServices seanceServices;

    @MockitoBean
    private ActiviteServices activiteServices;

    @MockitoBean
    private GoogleAgendaServices googleAgendaServices;

    @MockitoBean
    private MaterielServices materielServices;

    @MockitoBean
    private SalleConfigurationServices salleConfigurationServices;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @MockitoBean
    private JwtUtils jwtUtils;

    @Test
    void returnsSessionsWithOnlyTheApiKey() throws Exception {
        when(seanceServices.getCalendrierExterne(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 30)))
                .thenReturn(List.of(new SeanceCalendrierExterneResponse(42L, "Pilates – Débutants",
                        new ActiviteCalendrierResponse(5L, "Pilates", null, null),
                        new SalleConfiguration(7L, "Gymnase", "1 rue des Sports", "#4285F4"), "Séance annulée",
                        LocalDateTime.of(2026, 9, 8, 18, 0), LocalDateTime.of(2026, 9, 8, 19, 0), ESeance.ANNULEE)));

        mockMvc.perform(calendarRequest().header("X-API-Key", KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(42))
                .andExpect(jsonPath("$[0].titre").value("Pilates – Débutants"))
                .andExpect(jsonPath("$[0].activite.id").value(5))
                .andExpect(jsonPath("$[0].activite.nom").value("Pilates"))
                .andExpect(jsonPath("$[0].salle.id").value(7))
                .andExpect(jsonPath("$[0].salle.nom").value("Gymnase"))
                .andExpect(jsonPath("$[0].salle.couleur").value("#4285F4"))
                .andExpect(jsonPath("$[0].debut").value("2026-09-08T18:00:00"))
                .andExpect(jsonPath("$[0].etatSeance").value("ANNULEE"))
                .andExpect(jsonPath("$[0].presence").doesNotHaveJsonPath());
    }

    @Test
    void listsOnlyActivityNamesWithTheApiKey() throws Exception {
        when(activiteServices.getNomsDistincts()).thenReturn(List.of("Pilates", "Yoga"));

        mockMvc.perform(get("/externe/v1/activites").header("X-API-Key", KEY))
                .andExpect(status().isOk())
                .andExpect(content().json("[\"Pilates\", \"Yoga\"]"));
    }

    @Test
    void listsRoomsWithTheApiKey() throws Exception {
        when(salleConfigurationServices.getAll())
                .thenReturn(List.of(new SalleConfiguration(7L, "Gymnase", "1 rue des Sports", "#4285F4")));

        mockMvc.perform(get("/externe/v1/salles").header("X-API-Key", KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(7))
                .andExpect(jsonPath("$[0].nom").value("Gymnase"));
    }

    @Test
    void rejectsUnauthenticatedCatalogRequests() throws Exception {
        mockMvc.perform(get("/externe/v1/activites")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/externe/v1/salles").header("X-API-Key", "invalid"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(activiteServices, salleConfigurationServices);
    }

    @Test
    void rejectsMissingInvalidAndDuplicateKeysBeforeReadingSessions() throws Exception {
        mockMvc.perform(calendarRequest()).andExpect(status().isUnauthorized());
        mockMvc.perform(calendarRequest().header("X-API-Key", "invalid"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(calendarRequest().header("X-API-Key", KEY, "invalid"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(calendarRequest().param("apiKey", KEY)).andExpect(status().isUnauthorized());
        verifyNoInteractions(seanceServices);
    }

    @Test
    void keepsApiKeyAndUserAuthorizationIndependent() throws Exception {
        var administrator = user("admin@example.org").roles("ADMIN");
        mockMvc.perform(calendarRequest().with(administrator)).andExpect(status().isUnauthorized());
        mockMvc.perform(head(PATH).with(administrator)).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/activite/managed/1").header("X-API-Key", KEY)).andExpect(status().isUnauthorized());
        verifyNoInteractions(seanceServices);
    }

    @Test
    void validatesRequiredDatesAfterAuthentication() throws Exception {
        mockMvc.perform(get(PATH).header("X-API-Key", KEY)).andExpect(status().isBadRequest());
        mockMvc.perform(get(PATH).header("X-API-Key", KEY)
                        .param("dateDebut", "01-09-2026").param("dateFin", "2026-09-30"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(seanceServices);
    }

    @Test
    void returnsAnEmptyArrayWhenThereAreNoSessions() throws Exception {
        mockMvc.perform(calendarRequest().header("X-API-Key", KEY))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }

    private MockHttpServletRequestBuilder calendarRequest() {
        return get(PATH).param("dateDebut", "2026-09-01").param("dateFin", "2026-09-30");
    }

    @Nested
    @TestPropertySource(properties = "adhesion.security.calendrier.api-key=")
    class WithoutConfiguredKey {

        @Test
        void rejectsRequestsWhenTheKeyIsNotConfigured(@Autowired MockMvc disabledMockMvc) throws Exception {
            disabledMockMvc.perform(calendarRequest().header("X-API-Key", KEY))
                    .andExpect(status().isUnauthorized());
            disabledMockMvc.perform(calendarRequest().header("X-API-Key", ""))
                    .andExpect(status().isUnauthorized());
        }
    }
}
