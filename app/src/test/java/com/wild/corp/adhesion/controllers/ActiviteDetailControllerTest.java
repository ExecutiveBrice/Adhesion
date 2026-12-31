package com.wild.corp.adhesion.controllers;

import com.wild.corp.adhesion.models.Activite;
import com.wild.corp.adhesion.models.ActiviteNm1;
import com.wild.corp.adhesion.models.Adherent;
import com.wild.corp.adhesion.models.resources.ActiviteCatalogue;
import com.wild.corp.adhesion.repository.SectionRepository;
import com.wild.corp.adhesion.services.ActiviteServices;
import com.wild.corp.adhesion.services.GoogleAgendaServices;
import com.wild.corp.adhesion.services.MaterielServices;
import com.wild.corp.adhesion.services.SeanceServices;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Set;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = ActiviteController.class)
@ContextConfiguration(classes = {ActiviteController.class, SeanceControllerTest.SecurityTestConfiguration.class})
class ActiviteDetailControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean ActiviteServices activities;
    @MockitoBean SeanceServices events;
    @MockitoBean GoogleAgendaServices google;
    @MockitoBean MaterielServices materiel;
    @MockitoBean(name = "sectionRepository") SectionRepository sections;

    @Test
    void onlyAdministratorsWithAnAssignedSectionCanReadTheUnscopedDetail() throws Exception {
        Activite activity = new Activite();
        activity.setId(7L);
        activity.setNom("Danse");
        when(sections.existsByReferents_Username("gestion@example.org")).thenReturn(true);
        when(activities.getDetail(7L)).thenReturn(activity);
        mvc.perform(get("/activite/7").with(user("gestion@example.org").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.nom").value("Danse"));
        for (String role : new String[]{"USER", "ADMIN", "ENCADRANT"}) {
            mvc.perform(get("/activite/7").with(user("membre@example.org").roles(role)))
                    .andExpect(status().isForbidden());
        }
        verify(activities).getDetail(7L);
    }

    @Test
    void deniesUnassignedAdministratorsTheManagementListsButKeepsTheRegistrationCatalogue() throws Exception {
        var administrator = user("admin@example.org").roles("ADMIN", "USER");
        var activity = new Activite();
        activity.setId(7L);
        activity.setNom("Danse");
        when(activities.getCatalogue()).thenReturn(java.util.List.of(ActiviteCatalogue.from(activity)));

        mvc.perform(get("/activite/page").with(administrator)).andExpect(status().isForbidden());
        mvc.perform(get("/activite/all").with(administrator)).andExpect(status().isForbidden());
        mvc.perform(get("/activite/catalogue").with(administrator)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].nom").value("Danse"))
                .andExpect(jsonPath("$[0].equipes").doesNotExist())
                .andExpect(jsonPath("$[0].nbAdhesionsCompletes").doesNotExist());
        verify(activities).getCatalogue();
        verifyNoMoreInteractions(activities);
    }

    @Test
    void previousYearCatalogueNeverReturnsTheMemberAttachedToAnActivity() throws Exception {
        var activity = new ActiviteNm1();
        activity.setActiviteId(7L);
        activity.setNom("Danse");
        activity.setAdherent(new Adherent());
        when(activities.getAllNm1()).thenReturn(java.util.List.of(activity));

        mvc.perform(get("/activite/allNm1").with(user("admin@example.org").roles("ADMIN", "USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].activiteId").value(7))
                .andExpect(jsonPath("$[0].adherent").doesNotExist())
                .andExpect(jsonPath("$[0].tribu").doesNotExist());
    }

    @Test
    void managedDetailUsesTheAuthenticatedAccountToRestrictTheActivity() throws Exception {
        Activite activity = new Activite();
        activity.setId(7L);
        when(activities.getManagedDetail("referent@example.org", 7L)).thenReturn(activity);
        mvc.perform(get("/activite/managed/7").with(user("referent@example.org").roles("USER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(7));
        verify(activities).getManagedDetail("referent@example.org", 7L);
        verify(activities, never()).getDetail(any());
    }

    @Test
    void scopedListingPassesTheAuthenticatedAccountAndFiltersToTheService() throws Exception {
        when(activities.getManagedPage(eq("coach@example.org"), eq("Danse"), isNull(), isNull(),
                isNull(), isNull(), isNull(), any(), eq(Set.of(3L, 7L))))
                .thenReturn(org.springframework.data.domain.Page.empty());
        mvc.perform(get("/activite/managed/page").param("search", "Danse").param("sectionIds", "3", "7")
                        .with(user("coach@example.org").roles("ENCADRANT")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        verify(activities).getManagedPage(eq("coach@example.org"), eq("Danse"), isNull(), isNull(),
                isNull(), isNull(), isNull(), any(), eq(Set.of(3L, 7L)));
        mvc.perform(get("/activite/page").with(user("coach@example.org").roles("ENCADRANT")))
                .andExpect(status().isForbidden());
    }
}
