package com.wild.corp.adhesion.controllers;

import com.wild.corp.adhesion.models.resources.*;
import com.wild.corp.adhesion.security.SectionAccess;
import com.wild.corp.adhesion.services.MaterielServices;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.format.annotation.DateTimeFormat;

@CrossOrigin(origins = "*", maxAge = 3600)
@RestController
@RequestMapping("/materiel")
public class MaterielController {
    private static final String PEUT_ACCEDER_MATERIEL = "(hasRole('MEMBRECA') or (" + SectionAccess.HAS_ASSIGNMENT + "))";
    private static final String PEUT_CREER_EVENEMENT = PEUT_ACCEDER_MATERIEL + " and @materielServices.estOrganisateurAutorise(authentication.name)";
    private static final String PEUT_GERER_STOCK = PEUT_ACCEDER_MATERIEL + " and hasAnyRole('ADMIN', 'LOGISTIQUE')";
    private static final String PEUT_GERER_EMPRUNTS = PEUT_ACCEDER_MATERIEL + " and hasAnyRole('ADMIN', 'MEMBRECA')";
    private static final String PEUT_ADMINISTRER = PEUT_ACCEDER_MATERIEL + " and hasRole('ADMIN')";
    private final MaterielServices service;

    public MaterielController(MaterielServices service) { this.service = service; }

    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail erreur(ResponseStatusException exception) {
        return ProblemDetail.forStatusAndDetail(exception.getStatusCode(), exception.getReason());
    }

    @GetMapping
    @PreAuthorize(PEUT_ACCEDER_MATERIEL)
    public List<MaterielResponse> getAll() { return service.getAll(); }

    @GetMapping("/calendrier")
    @PreAuthorize(PEUT_ACCEDER_MATERIEL)
    public List<EmpruntCalendrierMaterielResponse> getCalendrier(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin) {
        return service.getCalendrier(debut, fin);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(PEUT_GERER_STOCK)
    public MaterielResponse create(@RequestBody MaterielRequest request) { return service.create(request); }

    @PutMapping("/{id}")
    @PreAuthorize(PEUT_GERER_STOCK)
    public MaterielResponse update(@PathVariable Long id, @RequestBody MaterielRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(PEUT_GERER_STOCK)
    public void delete(@PathVariable Long id) { service.delete(id); }

    @GetMapping("/disponibilites")
    @PreAuthorize(PEUT_CREER_EVENEMENT)
    public List<DisponibiliteMaterielResponse> getDisponibilites(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime debut,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime fin) {
        return service.getDisponibilites(debut, fin);
    }

    @GetMapping("/evenements/organisateurs")
    @PreAuthorize(PEUT_CREER_EVENEMENT)
    public List<OrganisateurEvenementResponse> getOrganisateursEvenement() {
        return service.getOrganisateursEvenement();
    }

    @PostMapping("/evenements")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(PEUT_CREER_EVENEMENT)
    public List<MaterielResponse> creerEvenement(@RequestBody EvenementMaterielRequest request,
            Authentication authentication) {
        return service.creerEvenement(request, authentication.getName());
    }

    @PostMapping("/{id}/retour")
    @PreAuthorize(PEUT_GERER_EMPRUNTS)
    public MaterielResponse restituer(@PathVariable Long id, Authentication authentication,
            @RequestBody(required = false) RetourMaterielRequest request) {
        return service.restituer(id, authentication.getName(), administrateur(authentication), request);
    }

    @PostMapping("/{id}/reservations/{reservationId}/emprunt")
    @PreAuthorize(PEUT_GERER_EMPRUNTS)
    public MaterielResponse commencerReservation(@PathVariable Long id, @PathVariable Long reservationId,
            Authentication authentication) {
        return service.commencerReservation(id, reservationId, authentication.getName(), administrateur(authentication));
    }

    @DeleteMapping("/{id}/reservations/{reservationId}")
    @PreAuthorize(PEUT_GERER_EMPRUNTS)
    public MaterielResponse annulerReservation(@PathVariable Long id, @PathVariable Long reservationId,
            Authentication authentication) {
        return service.annulerReservation(id, reservationId, authentication.getName(), administrateur(authentication));
    }

    @GetMapping("/membres-ca")
    @PreAuthorize(PEUT_ADMINISTRER)
    public List<MembreCAMaterielResponse> getMembresCA() { return service.getMembresCA(); }

    @GetMapping("/{id}/historique")
    @PreAuthorize(PEUT_ACCEDER_MATERIEL + " and hasAnyRole('ADMIN', 'MEMBRECA', 'LOGISTIQUE')")
    public List<EmpruntMaterielResponse> getHistorique(@PathVariable Long id) { return service.getHistorique(id); }

    @PatchMapping("/{id}/hors-service")
    @PreAuthorize(PEUT_ADMINISTRER)
    public MaterielResponse updateHorsService(@PathVariable Long id, @RequestBody HorsServiceRequest request,
            Authentication authentication) {
        return service.updateHorsService(id, request, authentication.getName());
    }

    private boolean administrateur(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_ADMIN"));
    }

    @GetMapping("/zonages")
    @PreAuthorize(PEUT_ACCEDER_MATERIEL)
    public List<ZonageConfiguration> getZonages() { return service.getZonages(); }

    @PostMapping("/zonages")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(PEUT_GERER_STOCK)
    public ZonageConfiguration createZonage(@RequestBody ZonageConfiguration request) {
        return service.createZonage(request);
    }

    @PutMapping("/zonages/{id}")
    @PreAuthorize(PEUT_GERER_STOCK)
    public ZonageConfiguration updateZonage(@PathVariable Long id, @RequestBody ZonageConfiguration request) {
        return service.updateZonage(id, request);
    }

    @DeleteMapping("/zonages/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(PEUT_GERER_STOCK)
    public void deleteZonage(@PathVariable Long id) { service.deleteZonage(id); }
}
