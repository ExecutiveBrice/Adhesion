package com.wild.corp.adhesion.controllers;

import com.wild.corp.adhesion.security.SectionAccess;
import com.wild.corp.adhesion.services.TeamManagementService;
import com.wild.corp.adhesion.services.TeamManagementService.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import java.security.Principal;
import java.util.List;

@lombok.extern.slf4j.Slf4j
@RestController @RequestMapping("/teams") @PreAuthorize("isAuthenticated()")
public class TeamManagementController {
    private final TeamManagementService service;
    public TeamManagementController(TeamManagementService service) { this.service = service; }
    public record Answer(@com.fasterxml.jackson.annotation.JsonProperty(value = "value", required = true) Boolean value) { }
    public record Reminder(String requestId) { }
    @PreAuthorize(SectionAccess.HAS_ASSIGNMENT)
    @GetMapping("/activities/{id}") public State state(@PathVariable Long id, Principal p) { return service.state(id, p.getName()); }
    @PreAuthorize(SectionAccess.HAS_ASSIGNMENT)
    @GetMapping("/activities/{id}/adhesions/{adhesionId}") public MemberDetails memberDetails(@PathVariable Long id, @PathVariable Long adhesionId, Principal p) {
        return service.memberDetails(id, adhesionId, p.getName());
    }

    @PreAuthorize(SectionAccess.HAS_ASSIGNMENT)
    @PostMapping("/activities/{id}/equipes") public TeamView create(@PathVariable Long id, @RequestBody TeamEdit body, Principal p) {
        return service.saveTeam(id, null, body, p.getName());
    }
    @PreAuthorize(SectionAccess.HAS_ASSIGNMENT)
    @PutMapping("/activities/{id}/equipes/{teamId}") public TeamView update(@PathVariable Long id, @PathVariable Long teamId, @RequestBody TeamEdit body, Principal p) {
        return service.saveTeam(id, teamId, body, p.getName());
    }
    @PreAuthorize(SectionAccess.HAS_ASSIGNMENT)
    @DeleteMapping("/activities/{id}/equipes/{teamId}") public void archive(@PathVariable Long id, @PathVariable Long teamId, Principal p) {
        service.archive(id, teamId, p.getName());
    }
    @PreAuthorize(SectionAccess.HAS_ASSIGNMENT)
    @DeleteMapping("/activities/{id}/equipes/{teamId}/chat/{chatId}/messages")
    public TeamView resetTeamChat(@PathVariable Long id, @PathVariable Long teamId, @PathVariable Long chatId, Principal p) {
        return service.resetTeamChat(id, teamId, chatId, p.getName());
    }
    @PreAuthorize(SectionAccess.HAS_ASSIGNMENT)
    @PutMapping("/activities/{id}/equipes/{teamId}/effectif") public TeamView roster(@PathVariable Long id, @PathVariable Long teamId, @RequestBody RosterEdit body, Principal p) {
        return service.roster(id, teamId, body, p.getName());
    }
    @GetMapping("/equipes/{teamId}/events") public List<EventView> events(@PathVariable Long teamId, Principal p) { return service.events(teamId, p.getName()); }
    @GetMapping("/events/{id}") public EventDetails eventDetails(@PathVariable Long id, Principal p) { return service.eventDetails(id, p.getName()); }
    @PostMapping("/events/reset-upcoming-participants")
    @PreAuthorize("hasRole('ADMIN')")
    public ResetParticipantsResult resetUpcomingParticipants(Principal principal) {
        ResetParticipantsResult result = service.resetUpcomingParticipants(principal.getName());
        log.warn("AUDIT action=resetUpcomingParticipants actor={} sessions={}", principal.getName(), result.nombreSeances());
        return result;
    }
    @PostMapping("/equipes/{teamId}/events") public EventView createEvent(@PathVariable Long teamId, @RequestBody EventEdit body, Principal p) { return service.createEvent(teamId, body, p.getName()); }
    @PostMapping("/events/{id}/publish") public EventView publish(@PathVariable Long id, Principal p) { return service.publish(id, p.getName()); }
    @PostMapping("/events/{id}/remind") public EventView remind(@PathVariable Long id, @RequestBody Reminder body, Principal p) { return service.remind(id, body.requestId(), p.getName()); }
    @PostMapping("/events/{id}/invitations/{invitationId}/publish") public EventView publishInvitation(@PathVariable Long id, @PathVariable Long invitationId, Principal p) {
        return service.publishInvitation(id, invitationId, p.getName());
    }
    @PostMapping("/events/{id}/invitations/{invitationId}/remind") public EventView remindInvitation(@PathVariable Long id, @PathVariable Long invitationId, @RequestBody Reminder body, Principal p) {
        return service.remindInvitation(id, invitationId, body.requestId(), p.getName());
    }
    @PostMapping("/events/{id}/cancel") public EventView cancel(@PathVariable Long id, Principal p) { return service.cancel(id, p.getName()); }
    @PutMapping("/events/{id}") public EventView reschedule(@PathVariable Long id, @RequestBody EventEdit body, Principal p) { return service.reschedule(id, body, p.getName()); }
    @GetMapping("/events/{id}/responsibility-candidates") public List<com.wild.corp.adhesion.models.resources.AdherentResponsabiliteResponse> responsibilityCandidates(@PathVariable Long id, Principal p) {
        return service.responsibilityCandidates(id, p.getName());
    }
    @PutMapping("/events/{id}/responsibilities") public EventView responsibilities(@PathVariable Long id,
            @RequestBody List<com.wild.corp.adhesion.models.resources.ResponsabiliteEquipeRequest> body, Principal p) {
        return service.responsibilities(id, body, p.getName());
    }
    @GetMapping("/events/{id}/responsibility-teams") public List<com.wild.corp.adhesion.services.ResponsabiliteSeanceServices.EquipeCandidate> responsibilityTeams(@PathVariable Long id, Principal p) {
        return service.responsibilityTeams(id, p.getName());
    }
    @PatchMapping("/events/{id}/invitations/{invitationId}/reply") public EventView reply(@PathVariable Long id, @PathVariable Long invitationId, @RequestBody Answer body, Principal p) {
        return service.reply(id, invitationId, body.value(), p.getName());
    }
    @PatchMapping("/events/{id}/invitations/{invitationId}/attendance") public EventView attendance(@PathVariable Long id, @PathVariable Long invitationId, @RequestBody Answer body, Principal p) {
        required(body); return service.attendance(id, invitationId, body.value(), p.getName());
    }
    private void required(Answer a) { if (a.value() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Réponse obligatoire"); }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ProblemDetail> businessError(ResponseStatusException exception) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(exception.getStatusCode(), exception.getReason());
        return ResponseEntity.status(exception.getStatusCode()).body(detail);
    }
}
