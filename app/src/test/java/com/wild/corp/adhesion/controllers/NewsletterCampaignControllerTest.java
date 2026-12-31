package com.wild.corp.adhesion.controllers;

import com.wild.corp.adhesion.models.Activite;
import com.wild.corp.adhesion.models.Adherent;
import com.wild.corp.adhesion.models.Adhesion;
import com.wild.corp.adhesion.models.Historique;
import com.wild.corp.adhesion.models.User;
import com.wild.corp.adhesion.repository.HistoriqueRepository;
import com.wild.corp.adhesion.repository.ActiviteRepository;
import com.wild.corp.adhesion.repository.SectionRepository;
import com.wild.corp.adhesion.services.*;
import com.wild.corp.adhesion.utils.Status;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import java.util.List;
import java.util.Set;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = {NewsletterCampaignController.class, MailController.class})
@ContextConfiguration(classes = {NewsletterCampaignController.class, MailController.class, NewsletterCampaignControllerTest.SecurityConfiguration.class})
class NewsletterCampaignControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean NewsletterCampaignService campaigns;
    @MockitoBean EmailService mail;
    @MockitoBean ActiviteRepository activities;
    @MockitoBean SectionRepository sections;
    @MockitoBean HistoriqueRepository history;

    @Test
    void reservesEveryCampaignEndpointForGlobalCommunication() throws Exception {
        mvc.perform(get("/newsletter/campaigns")).andExpect(status().isUnauthorized());
        for (String role : List.of("ADMIN", "BUREAU", "MEMBRECA", "USER", "ENCADRANT", "COMPTABLE", "LOGISTIQUE")) {
            mvc.perform(get("/newsletter/campaigns").with(user("member").roles(role))).andExpect(status().isForbidden());
            mvc.perform(get("/newsletter/campaigns/7").with(user("member").roles(role))).andExpect(status().isForbidden());
            mvc.perform(get("/newsletter/campaigns/7/status").with(user("member").roles(role))).andExpect(status().isForbidden());
            mvc.perform(post("/newsletter/campaigns/7/send").with(user("member").roles(role))
                    .contentType(MediaType.APPLICATION_JSON).content("{\"confirmationVersion\":\"v1\"}")).andExpect(status().isForbidden());
        }
        verifyNoInteractions(campaigns);
        Historique accepted = new Historique(); accepted.setCampaignId(7L); accepted.setCampaignStatus("ACCEPTED");
        when(campaigns.send(7L, "v1")).thenReturn(accepted);
        when(campaigns.status(7L)).thenReturn(accepted);
        var sender = user("sender").roles("COMMUNICATION_GLOBAL");
        mvc.perform(get("/newsletter/campaigns").with(sender)).andExpect(status().isOk());
        mvc.perform(get("/newsletter/campaigns/7").with(sender)).andExpect(status().isOk());
        mvc.perform(get("/newsletter/campaigns/7/status").with(sender)).andExpect(status().isOk());
        mvc.perform(post("/newsletter/campaigns/7/send").with(sender)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"confirmationVersion\":\"v1\"}"))
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.campaignStatus").value("ACCEPTED"));
    }

    @Test
    void reservesGlobalMailAndHistoryForGlobalCommunication() throws Exception {
        for (String role : List.of("ADMIN", "BUREAU", "MEMBRECA", "USER")) {
            var otherRole = user("member").roles(role);
            mvc.perform(get("/email/historique").with(otherRole)).andExpect(status().isForbidden());
            mvc.perform(post("/email/").with(otherRole).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/email/sendTemplate?templateId=6").with(otherRole)
                            .contentType(MediaType.APPLICATION_JSON).content("[]"))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(mail, history);

        mvc.perform(get("/email/historique").with(user("sender").roles("COMMUNICATION_GLOBAL")))
                .andExpect(status().isOk());
        verify(history).findAll();
    }

    @Test
    void allowsBrowserPreflightWithAuthorizationAndReturnsCorsHeaders() throws Exception {
        for (String path : List.of("/newsletter/campaigns?ngsw-bypass=true", "/newsletter/campaigns/7",
                "/newsletter/campaigns/7/status", "/newsletter/campaigns/7/send")) {
            String method = path.endsWith("/send") ? "POST" : "GET";
            mvc.perform(options(path).header("Origin", "http://localhost:4200")
                    .header("Access-Control-Request-Method", method)
                    .header("Access-Control-Request-Headers", "authorization,content-type"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Access-Control-Allow-Origin", "*"))
                    .andExpect(header().string("Access-Control-Allow-Methods", method))
                    .andExpect(header().string("Access-Control-Allow-Headers", "authorization, content-type"));
        }
        verifyNoInteractions(campaigns);
        when(campaigns.drafts()).thenReturn(List.of());
        mvc.perform(get("/newsletter/campaigns?ngsw-bypass=true").header("Origin", "http://localhost:4200")
                .with(user("sender").roles("COMMUNICATION_GLOBAL")))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", "*"))
                .andExpect(content().json("[]"));
    }

    @Test
    void upstreamErrorsHaveAnExplicitBodyWithoutAnErrorDispatchOrAuthenticationFailure() throws Exception {
        for (HttpStatus failure : List.of(HttpStatus.BAD_GATEWAY, HttpStatus.CONFLICT, HttpStatus.SERVICE_UNAVAILABLE)) {
            doThrow(new ResponseStatusException(failure,
                    "Brevo : lecture des brouillons impossible (HTTP 401). Vérifiez la clé API Brevo.")).when(campaigns).drafts();
            mvc.perform(get("/newsletter/campaigns").header("Origin", "http://localhost:4200")
                    .with(user("sender").roles("COMMUNICATION_GLOBAL")))
                    .andExpect(status().is(failure.value()))
                    .andExpect(header().string("Access-Control-Allow-Origin", "*"))
                    .andExpect(jsonPath("$.status").value(failure.value()))
                    .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("HTTP 401")))
                    .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getErrorMessage()).isNull())
                    .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getForwardedUrl()).isNull());
        }
    }

    @Test
    void removesTemplateTwoButPreservesConvocationsAndManualMailAndDisabledSetting() throws Exception {
        var sender = user("sender").roles("COMMUNICATION_GLOBAL");
        when(mail.isMailSendingEnabled()).thenReturn(true);
        mvc.perform(post("/email/sendTemplate?templateId=2").contentType(MediaType.APPLICATION_JSON)
                .content("[]").with(sender)).andExpect(status().isGone());
        verify(mail, never()).diffusionTemplate(any(), eq(2L));
        mvc.perform(post("/email/sendTemplate?templateId=6").contentType(MediaType.APPLICATION_JSON)
                .content("[]").with(sender)).andExpect(status().isOk());
        verify(mail).diffusionTemplate(List.of(), 6L);
        mvc.perform(post("/email/").contentType(MediaType.APPLICATION_JSON)
                .content("{\"subject\":\"Activités\",\"text\":\"Bonjour\",\"diffusion\":[]}")
                .with(sender)).andExpect(status().isOk());
        verify(mail).sendMessage(any());
        when(mail.isMailSendingEnabled()).thenReturn(false);
        mvc.perform(post("/email/sendTemplate?templateId=6").contentType(MediaType.APPLICATION_JSON)
                .content("[]").with(sender)).andExpect(status().isServiceUnavailable());
    }

    @Test
    void sectionMailResolvesOnlyRecipientsOfAuthorizedActivitiesAndRestrictsHistory() throws Exception {
        var manager = user("gestionnaire").roles("USER");
        when(sections.existsByIdAndReferents_Username(3L, "gestionnaire")).thenReturn(true);
        when(mail.isMailSendingEnabled()).thenReturn(true);
        Activite activity = new Activite();
        activity.setId(15L);
        activity.setNom("Basket");
        Adherent representative = new Adherent();
        representative.setUser(new User("parent@example.test", "password"));
        Adherent child = new Adherent();
        child.setUser(new User("enfant@example.test", "password"));
        child.setRepresentant(representative);
        child.setEmailRepresentant(true);
        addMembership(activity, representative, 1L, Status.VALIDEE.label);
        addMembership(activity, child, 2L, Status.VALIDEE.label);
        Adherent cancelled = new Adherent();
        cancelled.setUser(new User("annule@example.test", "password"));
        addMembership(activity, cancelled, 3L, Status.ANNULEE.label);
        Adherent waiting = new Adherent();
        waiting.setUser(new User("attente@example.test", "password"));
        addMembership(activity, waiting, 4L, Status.LISTE_ATTENTE.label);
        when(activities.findBySectionIdOrderByNomAsc(3L)).thenReturn(List.of(activity));
        when(activities.findBySectionIdAndIdInOrderByNomAsc(3L, Set.of(15L))).thenReturn(List.of(activity));
        when(activities.findBySectionIdAndIdInOrderByNomAsc(3L, Set.of(15L, 99L))).thenReturn(List.of(activity));

        mvc.perform(get("/email/sections/3/activities")).andExpect(status().isUnauthorized());
        mvc.perform(get("/email/sections/3/activities").with(manager)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(15))
                .andExpect(jsonPath("$[0].nom").value("Basket"));
        mvc.perform(get("/email/sections/4/activities").with(manager)).andExpect(status().isForbidden());
        verify(activities, never()).findBySectionIdOrderByNomAsc(4L);

        mvc.perform(post("/email/sections/4").with(manager).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"activityIds":[15],"subject":"Basket","text":"Bonjour"}
                                """))
                .andExpect(status().isForbidden());
        mvc.perform(post("/email/sections/3").with(manager).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"activityIds":[15,99],"subject":"Basket","text":"Bonjour"}
                                """))
                .andExpect(status().isNotFound());
        verify(mail, never()).sendSectionMessage(any(), any(), any(), any());

        mvc.perform(post("/email/sections/3").with(manager).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"activityIds":[15],"subject":"Basket","text":"Bonjour",
                                 "destinataires":["autre@example.test"]}
                                """))
                .andExpect(status().isOk());
        verify(mail).sendSectionMessage(argThat(message -> message.getSubject().equals("Basket")),
                eq(3L), eq("Basket"), eq(List.of("parent@example.test")));

        mvc.perform(get("/email/sections/3/historique").with(manager)).andExpect(status().isOk());
        mvc.perform(get("/email/sections/4/historique").with(manager)).andExpect(status().isForbidden());
        mvc.perform(get("/email/historique").with(manager)).andExpect(status().isForbidden());
        verify(history).findBySectionIdOrderByDateEnvoiDesc(3L);
        verifyNoMoreInteractions(history);
    }

    private void addMembership(Activite activity, Adherent person, Long id, String status) {
        Adhesion adhesion = new Adhesion();
        adhesion.setId(id);
        adhesion.setAdherent(person);
        adhesion.setStatutActuel(status);
        activity.getAdhesions().add(adhesion);
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EnableWebSecurity
    @EnableMethodSecurity
    static class SecurityConfiguration {
        @Bean SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
            return http.csrf(csrf -> csrf.disable()).authorizeHttpRequests(a -> a.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                    .anyRequest().authenticated())
                    .httpBasic(Customizer.withDefaults()).build();
        }
    }
}
