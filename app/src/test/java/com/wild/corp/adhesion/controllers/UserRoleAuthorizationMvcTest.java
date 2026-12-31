package com.wild.corp.adhesion.controllers;

import com.wild.corp.adhesion.models.ERole;
import com.wild.corp.adhesion.models.Seance;
import com.wild.corp.adhesion.repository.AdherentRepository;
import com.wild.corp.adhesion.repository.SeanceRepository;
import com.wild.corp.adhesion.repository.SectionRepository;
import com.wild.corp.adhesion.security.WebSecurityConfig;
import com.wild.corp.adhesion.security.jwt.AuthEntryPointJwt;
import com.wild.corp.adhesion.security.jwt.JwtUtils;
import com.wild.corp.adhesion.services.AdhesionServices;
import com.wild.corp.adhesion.services.PresenceServices;
import com.wild.corp.adhesion.services.SeanceServices;
import com.wild.corp.adhesion.services.UserDetailsService;
import com.wild.corp.adhesion.services.UserServices;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = UserController.class)
@ContextConfiguration(classes = {UserController.class, WebSecurityConfig.class, AuthEntryPointJwt.class})
class UserRoleAuthorizationMvcTest {
    @Autowired private MockMvc mockMvc;
    @MockitoBean private UserServices userServices;
    @MockitoBean private PresenceServices presenceServices;
    @MockitoBean private SeanceServices seanceServices;
    @MockitoBean private AdhesionServices adhesionServices;
    @MockitoBean private SeanceRepository seanceRepository;
    @MockitoBean(name = "sectionRepository") private SectionRepository sectionRepository;
    @MockitoBean private AdherentRepository adherentRepository;
    @MockitoBean private UserDetailsService userDetailsService;
    @MockitoBean private JwtUtils jwtUtils;
    @MockitoBean private AuthenticationManager authenticationManager;

    @Test
    void encadrantCanReadTheirSessions() throws Exception {
        mockMvc.perform(get("/user/evenementsDuJour")
                .with(user("encadrant@example.test").roles("ENCADRANT")))
                .andExpect(status().isOk());
        verify(userServices).getSeancesDuJourForUser("encadrant@example.test");
    }

    @Test
    void sessionListUsesAssignmentsRatherThanAReferentRole() throws Exception {
        mockMvc.perform(get("/user/evenementsDuJour")
                .with(user("prof@example.test").roles("PROF")))
                .andExpect(status().isOk());
        verify(userServices).getSeancesDuJourForUser("prof@example.test");
    }

    @Test
    void managerCanReadAndUpdateAttendanceOnlyForSessionsInAssignedSections() throws Exception {
        var manager = user("gestionnaire@example.test").roles("USER");
        when(sectionRepository.existsByReferents_Username("gestionnaire@example.test")).thenReturn(true);
        var seance = new Seance();
        seance.setId(8L);
        when(seanceRepository.findByIdAndManagedSection(8L, "gestionnaire@example.test")).thenReturn(Optional.of(seance));

        mockMvc.perform(get("/user/sections/evenements").param("date", "2026-09-02").with(manager))
                .andExpect(status().isOk());
        verify(userServices).getSeancesDuJourForSections(LocalDate.of(2026, 9, 2), "gestionnaire@example.test", false);
        mockMvc.perform(get("/user/sections/evenements/8/presences").with(manager)).andExpect(status().isOk());
        mockMvc.perform(patch("/user/sections/evenements/8/presences/12").with(manager)
                .contentType(APPLICATION_JSON).content("{\"presence\":true}")).andExpect(status().isOk());
        verify(presenceServices).getPresencesForSession(seance);
        verify(presenceServices).updatePresenceForSession(seance, 12L, true);

        mockMvc.perform(get("/user/sections/evenements/9/presences").with(manager)).andExpect(status().isNotFound());
        mockMvc.perform(patch("/user/sections/evenements/9/presences/13").with(manager)
                .contentType(APPLICATION_JSON).content("{\"presence\":true}")).andExpect(status().isNotFound());
        mockMvc.perform(patch("/user/sections/evenements/9/commentaire").with(manager)
                .contentType(APPLICATION_JSON).content("{\"commentaire\":\"Commentaire\"}")).andExpect(status().isNotFound());
        mockMvc.perform(get("/user/sections/evenements").param("date", "2026-09-02")
                .with(user("sans-section@example.test").roles("USER"))).andExpect(status().isForbidden());
    }

    @Test
    void deniesUnassignedAdministratorsAllSectionAttendanceRequests() throws Exception {
        var administrator = user("admin@example.test").roles("ADMIN");
        mockMvc.perform(get("/user/sections/evenements").param("date", "2026-09-02").with(administrator))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/user/sections/evenements/8/presences").with(administrator))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/user/sections/evenements/8/presences/12").with(administrator)
                .contentType(APPLICATION_JSON).content("{\"presence\":true}")).andExpect(status().isForbidden());
        mockMvc.perform(patch("/user/sections/evenements/8/commentaire").with(administrator)
                .contentType(APPLICATION_JSON).content("{\"commentaire\":\"Commentaire\"}")).andExpect(status().isForbidden());
        verifyNoInteractions(userServices, seanceRepository, presenceServices, seanceServices);
    }

    @Test
    void retiredRoleCannotBeAssigned() throws Exception {
        mockMvc.perform(post("/user/grantUser").with(user("admin@example.test").roles("ADMIN"))
                .param("userEmail", "member@example.test")
                .contentType(APPLICATION_JSON).content("ROLE_SECRETAIRE"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(userServices);
    }

    @Test
    void administratorCanGrantOrdinaryRole() throws Exception {
        mockMvc.perform(post("/user/grantUser").with(user("admin@example.test").roles("ADMIN"))
                .param("userEmail", "member@example.test")
                .contentType(APPLICATION_JSON).content("ROLE_ENCADRANT"))
                .andExpect(status().isOk());
        verify(userServices).findByEmail("member@example.test");
        verify(userServices).grantUser(eq(ERole.ROLE_ENCADRANT), any());
    }

    @Test
    void administratorCanGrantMembreCaRole() throws Exception {
        mockMvc.perform(post("/user/grantUser").with(user("admin@example.test").roles("ADMIN"))
                .param("userEmail", "member@example.test")
                .contentType(APPLICATION_JSON).content("ROLE_MEMBRECA"))
                .andExpect(status().isOk());
        verify(userServices).grantUser(eq(ERole.ROLE_MEMBRECA), any());
    }

    @Test
    void administratorCanGrantShopManagerRole() throws Exception {
        mockMvc.perform(post("/user/grantUser").with(user("admin@example.test").roles("ADMIN"))
                .param("userEmail", "member@example.test")
                .contentType(APPLICATION_JSON).content("ROLE_RESPONSABLE_BOUTIQUE"))
                .andExpect(status().isOk());
        verify(userServices).grantUser(eq(ERole.ROLE_RESPONSABLE_BOUTIQUE), any());
    }

    @Test
    void retiredRoleGrantsNoRoleAssignmentRights() throws Exception {
        mockMvc.perform(post("/user/grantUser").with(user("former@example.test").roles("SECRETAIRE"))
                .param("userEmail", "member@example.test")
                .contentType(APPLICATION_JSON).content("ROLE_ADMIN"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(userServices);
    }

    @Test
    void administratorCanGrantAndRevokeLogisticsRole() throws Exception {
        mockMvc.perform(post("/user/grantUser").with(user("admin@example.test").roles("ADMIN"))
                .param("userEmail", "member@example.test")
                .contentType(APPLICATION_JSON).content("ROLE_LOGISTIQUE"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/user/unGrantUser").with(user("admin@example.test").roles("ADMIN"))
                .param("userEmail", "member@example.test")
                .contentType(APPLICATION_JSON).content("ROLE_LOGISTIQUE"))
                .andExpect(status().isOk());
        verify(userServices).grantUser(eq(ERole.ROLE_LOGISTIQUE), any());
        verify(userServices).unGrantUser(eq(ERole.ROLE_LOGISTIQUE), any());
    }

    @Test
    void membreCaCannotChangeRoles() throws Exception {
        mockMvc.perform(post("/user/grantUser").with(user("member@example.test").roles("MEMBRECA"))
                .param("userEmail", "member@example.test")
                .contentType(APPLICATION_JSON).content("ROLE_ENCADRANT"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(userServices);
    }

    @Test
    void siteAdministratorCanGrantSiteAdministratorRole() throws Exception {
        mockMvc.perform(post("/user/grantUser").with(user("admin@example.test").roles("ADMIN"))
                .param("userEmail", "member@example.test")
                .contentType(APPLICATION_JSON).content("ROLE_ADMIN"))
                .andExpect(status().isOk());
        verify(userServices).grantUser(eq(ERole.ROLE_ADMIN), any());
    }

    @Test
    void ordinaryUserCannotChangeRoles() throws Exception {
        mockMvc.perform(post("/user/grantUser").with(user("member@example.test").roles("USER"))
                .param("userEmail", "member@example.test")
                .contentType(APPLICATION_JSON).content("ROLE_ENCADRANT"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(userServices);
    }

    @Test
    void userRoleCannotBeRemoved() throws Exception {
        mockMvc.perform(post("/user/unGrantUser").with(user("admin@example.test").roles("ADMIN"))
                .param("userEmail", "member@example.test")
                .contentType(APPLICATION_JSON).content("ROLE_USER"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(userServices);
    }
}
