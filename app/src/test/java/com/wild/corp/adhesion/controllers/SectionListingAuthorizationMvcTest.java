package com.wild.corp.adhesion.controllers;

import com.wild.corp.adhesion.repository.SectionRepository;
import com.wild.corp.adhesion.services.AdherentServices;
import com.wild.corp.adhesion.services.AdhesionServices;
import com.wild.corp.adhesion.services.RappelServices;
import com.wild.corp.adhesion.services.ReportingService;
import com.wild.corp.adhesion.services.UserServices;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {AdherentController.class, AdhesionController.class, ReportingController.class})
@ContextConfiguration(classes = {AdherentController.class, AdhesionController.class, ReportingController.class,
        SeanceControllerTest.SecurityTestConfiguration.class})
class SectionListingAuthorizationMvcTest {
    private static final List<String> REPORTING_SUMMARY_ENDPOINTS = List.of(
            "/reporting/getAllBasket", "/reporting/getAllGeneral", "/reporting/getAllAdhesions");
    private static final String REPORTING_EXPORT_ENDPOINT = "/reporting/adhesionsExport";

    @Autowired MockMvc mvc;
    @MockitoBean(name = "sectionRepository") SectionRepository sections;
    @MockitoBean AdherentServices adherents;
    @MockitoBean AdhesionServices adhesions;
    @MockitoBean ReportingService reporting;
    @MockitoBean RappelServices reminders;
    @MockitoBean UserServices users;

    @Test
    void deniesUnassignedAdministratorsAllMemberAndMembershipListingsAndDetailedExports() throws Exception {
        var admin = user("admin@example.org").roles("ADMIN", "USER");
        for (String endpoint : List.of(
                "/adherent/page", "/adherent/managed/page", "/adherent/all", "/adherent/allFlat",
                "/adherent/allLite", "/adherent/allId", "/adherent/allExportLite",
                "/adhesion/page", "/adhesion/managed/page", "/adhesion/all", "/adhesion/liteBysection",
                REPORTING_EXPORT_ENDPOINT)) {
            mvc.perform(get(endpoint).with(admin)).andExpect(status().isForbidden());
        }
        verifyNoInteractions(adherents, adhesions, reporting);
    }

    @Test
    void appliesAnAdministratorSectionAssignmentOnEachRequest() throws Exception {
        var admin = user("admin@example.org").roles("ADMIN", "USER");
        when(sections.existsByReferents_Username("admin@example.org")).thenReturn(true);
        mvc.perform(get("/adherent/page").with(admin)).andExpect(status().isOk());
        mvc.perform(get("/adhesion/page").with(admin)).andExpect(status().isOk());
        when(sections.existsByReferents_Username("admin@example.org")).thenReturn(false);
        mvc.perform(get("/adherent/page").with(admin)).andExpect(status().isForbidden());
        mvc.perform(get("/adhesion/page").with(admin)).andExpect(status().isForbidden());
    }

    @Test
    void deniesUnassignedAdministratorsTheMembershipManagementActions() throws Exception {
        var admin = user("admin@example.org").roles("ADMIN", "USER");
        mvc.perform(get("/adhesion/choisirStatut").param("adhesionId", "10")
                        .param("statutActuel", "Validée").with(admin))
                .andExpect(status().isForbidden());
        mvc.perform(post("/adhesion/savePaiement").param("adhesionId", "10").with(admin)
                        .contentType(APPLICATION_JSON).content("{\"montant\":10}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(adhesions);
    }

    @Test
    void allowsASectionManagerToEditAMembershipOnlyAfterTheScopeCheck() throws Exception {
        var manager = user("gestionnaire@example.org").roles("USER");
        when(sections.existsByReferents_Username("gestionnaire@example.org")).thenReturn(true);
        doThrow(new AccessDeniedException("Section non gérée")).when(adhesions)
                .requireMembershipManagement(any(Authentication.class), eq(11L));

        mvc.perform(get("/adhesion/updateFlag").param("adhesionId", "10").param("statut", "true").with(manager))
                .andExpect(status().isOk());
        mvc.perform(get("/adhesion/updateFlag").param("adhesionId", "11").param("statut", "true").with(manager))
                .andExpect(status().isForbidden());

        verify(adhesions).updateFlag(10L, true);
        verify(adhesions, never()).updateFlag(11L, true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"USER", "ADMIN", "BUREAU", "COMPTABLE"})
    void deniesReportingWithoutTheBoardMemberRoleEvenWithASectionAssignment(String role) throws Exception {
        var member = user("membre@example.org").roles(role);
        when(sections.existsByReferents_Username("membre@example.org")).thenReturn(true);
        for (String endpoint : REPORTING_SUMMARY_ENDPOINTS) {
            mvc.perform(get(endpoint).with(member)).andExpect(status().isForbidden());
        }
        mvc.perform(get(REPORTING_EXPORT_ENDPOINT).with(member)).andExpect(status().isForbidden());
        verifyNoInteractions(reporting);
    }

    @Test
    void allowsBoardMembersToViewReportingAndRequiresASectionAssignmentForTheExport() throws Exception {
        var boardMember = user("conseil@example.org").roles("MEMBRECA");
        for (String endpoint : REPORTING_SUMMARY_ENDPOINTS) {
            mvc.perform(get(endpoint).with(boardMember)).andExpect(status().isOk());
        }
        mvc.perform(get(REPORTING_EXPORT_ENDPOINT).with(boardMember)).andExpect(status().isForbidden());
        when(sections.existsByReferents_Username("conseil@example.org")).thenReturn(true);
        mvc.perform(get(REPORTING_EXPORT_ENDPOINT).with(boardMember)).andExpect(status().isOk());
    }
}
