package com.wild.corp.adhesion.controllers;


import com.wild.corp.adhesion.models.Activite;
import com.wild.corp.adhesion.models.Adherent;
import com.wild.corp.adhesion.models.EmailContent;
import com.wild.corp.adhesion.models.Historique;
import com.wild.corp.adhesion.models.resources.Groupe;
import com.wild.corp.adhesion.repository.HistoriqueRepository;
import com.wild.corp.adhesion.repository.ActiviteRepository;
import com.wild.corp.adhesion.repository.SectionRepository;
import com.wild.corp.adhesion.services.EmailService;
import com.wild.corp.adhesion.utils.Status;
import jakarta.transaction.Transactional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@RestController
@CrossOrigin(origins = "*", maxAge = 3600)
@RequestMapping("/email")
public class MailController {

    @Autowired
    private EmailService emailService;

    @Autowired
    private ActiviteRepository activities;

    @Autowired
    private SectionRepository sections;

    @Autowired
    HistoriqueRepository historiqueRepository;

    public record SectionMail(Set<Long> activityIds, String subject, String text) { }
    public record SectionMailActivity(Long id, String nom, String horaire) { }

    @GetMapping("/sections/{sectionId}/activities")
    @PreAuthorize("isAuthenticated()")
    public List<SectionMailActivity> sectionMailActivities(@PathVariable Long sectionId, Principal principal) {
        requireManagedSection(sectionId, principal);
        return activities.findBySectionIdOrderByNomAsc(sectionId).stream()
                .map(activity -> new SectionMailActivity(activity.getId(), activity.getNom(), activity.getHoraire()))
                .toList();
    }

    @GetMapping("/sections/{sectionId}/historique")
    @PreAuthorize("isAuthenticated()")
    public List<Historique> sectionHistory(@PathVariable Long sectionId, Principal principal) {
        requireManagedSection(sectionId, principal);
        return historiqueRepository.findBySectionIdOrderByDateEnvoiDesc(sectionId);
    }

    @PostMapping("/sections/{sectionId}")
    @PreAuthorize("isAuthenticated()")
    @Transactional
    public Historique sendSectionMail(@PathVariable Long sectionId, @RequestBody SectionMail request, Principal principal) {
        requireManagedSection(sectionId, principal);
        if (request.activityIds() == null || request.activityIds().isEmpty() || request.activityIds().stream().anyMatch(Objects::isNull)
                || request.subject() == null || request.subject().isBlank() || request.subject().length() > 255
                || request.text() == null || request.text().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Sélectionnez des activités et renseignez le message");
        }
        var selectedActivities = activities.findBySectionIdAndIdInOrderByNomAsc(sectionId, request.activityIds());
        if (selectedActivities.size() != request.activityIds().size()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Une activité est introuvable dans la saison en cours de cette section");
        }
        if (!emailService.isMailSendingEnabled()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "L’envoi d’e-mails est désactivé");
        }
        var recipients = selectedActivities.stream().flatMap(activity -> activity.getAdhesions().stream())
                .filter(adhesion -> !Status.ANNULEE.label.equals(adhesion.getStatutActuel())
                        && !Status.LISTE_ATTENTE.label.equals(adhesion.getStatutActuel()))
                .map(adhesion -> contactEmail(adhesion.getAdherent()))
                .filter(Objects::nonNull).distinct().toList();
        String listing = selectedActivities.stream().map(Activite::getNom).distinct().collect(Collectors.joining(", "));
        EmailContent mail = new EmailContent();
        mail.setSubject(request.subject().strip());
        mail.setText(request.text());
        return emailService.sendSectionMessage(mail, sectionId, listing, recipients);
    }

    private void requireManagedSection(Long sectionId, Principal principal) {
        if (!sections.existsByIdAndReferents_Username(sectionId, principal.getName())) {
            throw new AccessDeniedException("Cette section ne vous est pas confiée");
        }
    }

    private String contactEmail(Adherent adherent) {
        Adherent contact = Boolean.TRUE.equals(adherent.getEmailRepresentant()) && adherent.getRepresentant() != null
                ? adherent.getRepresentant() : adherent;
        return contact.getUser() == null ? null : contact.getUser().getUsername();
    }

    @GetMapping("/historique")
    @PreAuthorize("hasRole('COMMUNICATION_GLOBAL')")
    public ResponseEntity<?> historique() {

        return ResponseEntity.ok(historiqueRepository.findAll());

    }

    @PostMapping(value = "/sendTemplate")
    @PreAuthorize("hasRole('COMMUNICATION_GLOBAL')")
    public ResponseEntity<Historique> sendTemplate(@RequestBody List<Groupe> maillingListe, @RequestParam(value = "templateId") Long templateId) {
        if (Long.valueOf(2).equals(templateId)) {
            return ResponseEntity.status(HttpStatus.GONE).build();
        }
        log.debug("send sendTemplate " + templateId);
        if (!emailService.isMailSendingEnabled()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }

        Historique historique =  emailService.diffusionTemplate(maillingListe, templateId);

        return new ResponseEntity<>(historique, HttpStatus.OK);
    }

    @RequestMapping(value = "/", method = RequestMethod.POST)
    @PreAuthorize("hasRole('COMMUNICATION_GLOBAL')")
    public ResponseEntity<Historique> send(@RequestBody EmailContent mail) {
        log.debug("send mail ");
        if (!emailService.isMailSendingEnabled()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
        Historique historique = emailService.sendMessage(mail);
        return new ResponseEntity<>(historique, HttpStatus.OK);
    }

}
