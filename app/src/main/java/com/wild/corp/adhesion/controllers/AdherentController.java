package com.wild.corp.adhesion.controllers;

import com.wild.corp.adhesion.security.SectionAccess;
import com.wild.corp.adhesion.models.Adherent;
import com.wild.corp.adhesion.models.ERole;
import com.wild.corp.adhesion.models.resources.AdherentLite;
import com.wild.corp.adhesion.services.AdherentServices;
import com.wild.corp.adhesion.services.RappelServices;
import com.wild.corp.adhesion.services.UserServices;
import com.wild.corp.adhesion.repository.SectionRepository;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.websocket.server.PathParam;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Set;


@CrossOrigin(origins = "*", maxAge = 3600)
@RestController
@RequestMapping("/adherent")
@Slf4j
public class AdherentController {

    @Autowired
    AdherentServices adherentServices;
    @Autowired
    SectionRepository sectionRepository;
    @Autowired
    UserServices userServices;
    @Autowired
    RappelServices rappelServices;

    @PostMapping("/nouvelleAnnee")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> nouvelleAnnee(Authentication principal) {
        log.warn("AUDIT action=nouvelleAnnee actor={}", principal.getName());
        adherentServices.nouvelleAnnee();
        return ResponseEntity.ok("nouvelleAnnee");
    }
//
//    @GetMapping("/refreshAccords")
//    public ResponseEntity<?> refreshAccords() {
//        adherentServices.refreshAccords();
//        return ResponseEntity.ok("refreshAccords");
//    }

    @PostMapping("/cleanNotification")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> cleanNotification(Authentication principal) {
        log.warn("AUDIT action=cleanNotification actor={}", principal.getName());
        adherentServices.cleanNotification();
        return ResponseEntity.ok("cleanNotification");
    }

    @PostMapping("/rappel")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> rappel(Authentication principal) {
        log.warn("AUDIT action=rappel actor={}", principal.getName());
        int rappelsEnvoyes = rappelServices.envoyerRappels();
        return ResponseEntity.ok(rappelsEnvoyes);
    }

    @DeleteMapping("/cleanUserAlone")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> getAllAlone(Authentication principal) {
        log.warn("AUDIT action=cleanUserAlone actor={}", principal.getName());
        userServices.getAllAlone();
        return ResponseEntity.ok("cleanUserAlone");
    }


    @DeleteMapping("/deleteAdherent")
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<?> deleteAdherent(Authentication principal, @PathParam("adherentId") Long adherentId) {
        log.info("deleteAdherent by " + principal.getName() + " for adherent id " + adherentId);
        adherentServices.deleteAdherent(adherentId);
        return ResponseEntity.ok(adherentId + " deleted");
    }


    @PostMapping("/update")
    @PreAuthorize("hasAnyRole('USER', 'MEMBRECA', 'ADMIN') or (" + SectionAccess.HAS_ASSIGNMENT + ")")
    public ResponseEntity<?> update(Authentication principal, @RequestBody AdherentLite adherent) {
        boolean profileOnly = adherentServices.prepareProfileUpdate(principal, adherent);

        if(adherent.getId() == null){
            log.info("newAdherentDansTribu by " + principal.getName() + " for adherent " + adherent.getPrenom());

            Adherent newAdherent = adherentServices.saveNewAdherent(adherent);
            adherentServices.addModification(principal.getName(), newAdherent.getId(), "Ajout du nouvel adhérent");

            return ResponseEntity.ok(newAdherent);
        }else {
            log.info("update by " + principal.getName() + " for adherent id " + adherent.getId());
            AdherentLite adh;
            try {
                adh = adherentServices.update(adherent, profileOnly);
            } catch (AccessDeniedException exception) {
                throw exception;
            } catch (Exception p) {
                if (p.getMessage() != null && p.getMessage().contains("duplicate key value violates unique constraint")) {

                    return ResponseEntity.status(HttpStatus.CONFLICT).body("duplicate key value violates unique constraint");
                }else{
                    return ResponseEntity.status(HttpStatus.CONFLICT).body(p.getMessage());
                }
            }

            adherentServices.addModification(principal.getName(), adherent.getId(), "Mise à jour des données personnelles de l'adhérent");
            return ResponseEntity.ok(adh);
        }
    }

    @PostMapping("/addVisite")
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<?> addVisite(Authentication principal, @PathParam("adherentId") Long adherentId) {
        log.info("addVisite by " + principal.getName() + " for adherent id " + adherentId);
        return ResponseEntity.ok(adherentServices.addVisite(principal.getName(), adherentId));
    }

    @GetMapping("/all")
    @PreAuthorize(SectionAccess.HAS_ASSIGNMENT + " and hasAnyRole('MODERATOR', 'BUREAU', 'MEMBRECA', 'ADMIN')")
    public ResponseEntity<?> getAll(Authentication principal) {
        log.info("getAll by " + principal.getName());
        return ResponseEntity.ok(adherentServices.getAll());
    }

    @PostMapping("/regenerate")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> regenerate(Authentication principal, @PathParam("adherentId") Long adherentId) {
        log.warn("AUDIT action=regenerate actor={} adherentId={}", principal.getName(), adherentId);
        adherentServices.regenerate(adherentId);
        return ResponseEntity.ok("regenerate");
    }

    @GetMapping("/allFlat")
    @PreAuthorize(SectionAccess.HAS_ASSIGNMENT + " and hasAnyRole('MODERATOR', 'BUREAU', 'MEMBRECA', 'ADMIN')")
    public ResponseEntity<?> getAllFlat(Authentication principal) {
        log.info("getAllFlat by " + principal.getName());
        return ResponseEntity.ok(adherentServices.getAllFlat());
    }

    @GetMapping("/page")
    @PreAuthorize(SectionAccess.HAS_ASSIGNMENT + " and hasAnyRole('MODERATOR', 'BUREAU', 'MEMBRECA', 'ADMIN')")
    public ResponseEntity<?> getPage(Authentication principal,
                                     @RequestParam(defaultValue = "") String search,
                                     @RequestParam(defaultValue = "") String activite,
                                     @RequestParam(defaultValue = "") String activiteNm1,
                                     @RequestParam(defaultValue = "") Set<Long> sectionIds,
                                     @PageableDefault(size = 20, sort = {"nom", "prenom"}) Pageable pageable) {
        log.info("getPage by " + principal.getName());
        return ResponseEntity.ok(adherentServices.getPage(search, activite, activiteNm1, pageable, sectionIds));
    }

    @GetMapping("/managed/page")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getManagedPage(Authentication principal,
                                            @RequestParam(defaultValue = "") String search,
                                            @RequestParam(defaultValue = "") String activite,
                                            @RequestParam(defaultValue = "") String activiteNm1,
                                            @RequestParam(defaultValue = "") Set<Long> sectionIds,
                                            @PageableDefault(size = 20, sort = {"nom", "prenom"}) Pageable pageable) {
        if (!sectionRepository.existsByReferents_Username(principal.getName())) {
            throw new AccessDeniedException("Aucune section ne vous est confiée");
        }
        return ResponseEntity.ok(adherentServices.getPage(search, activite, activiteNm1, pageable, sectionIds));
    }
    @GetMapping("/allExportLite")
    @PreAuthorize(SectionAccess.HAS_ASSIGNMENT + " and hasAnyRole('MODERATOR', 'BUREAU', 'MEMBRECA', 'ADMIN')")
    public ResponseEntity<?> getAllExportLite(Authentication principal) {
        log.info("getAllExportLite by " + principal.getName());
        return ResponseEntity.ok(adherentServices.getAllExportFlat());
    }
    @GetMapping("/allLite")
    @PreAuthorize(SectionAccess.HAS_ASSIGNMENT + " and hasAnyRole('MODERATOR', 'BUREAU', 'MEMBRECA', 'ADMIN')")
    public ResponseEntity<?> getAllLite(Authentication principal) {
        log.info("getAllLite by " + principal.getName());
        return ResponseEntity.ok(adherentServices.getAll());
    }

    @GetMapping("/allId")
    @PreAuthorize(SectionAccess.HAS_ASSIGNMENT + " and hasAnyRole('MODERATOR', 'BUREAU', 'MEMBRECA', 'ADMIN')")
    public ResponseEntity<?> getAllId(Authentication principal) {
        log.info("getAllId by " + principal.getName());
        return ResponseEntity.ok(adherentServices.getAllId());
    }

    @GetMapping("/getAllCours")
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<?> getAllCours(Authentication principal, Authentication currentAuth) {
        log.info("getAllCours by " + principal.getName());
        return ResponseEntity.ok(adherentServices.getAllCours(principal.getName()));
    }

    @GetMapping("/getById")
    @PreAuthorize(SectionAccess.HAS_ASSIGNMENT + " and hasAnyRole('MODERATOR', 'BUREAU', 'MEMBRECA', 'ADMIN')")
    public ResponseEntity<Adherent> getById(Authentication principal, @RequestParam Long adherentId) {
        log.info("getById by " + principal.getName() + " for adherent id " + adherentId);
        return ResponseEntity.ok(adherentServices.getById(adherentId));
    }

    @GetMapping("/managed/profile")
    @PreAuthorize(SectionAccess.HAS_ASSIGNMENT)
    public ResponseEntity<Adherent> getEditableProfile(@RequestParam Long adherentId) {
        return ResponseEntity.ok(adherentServices.getById(adherentId));
    }

    @GetMapping("/getByRole")
    @PreAuthorize(SectionAccess.HAS_ASSIGNMENT + " and hasAnyRole('MODERATOR', 'BUREAU', 'MEMBRECA', 'ADMIN')")
    public ResponseEntity<?> getByRole(Authentication principal, @RequestParam("role") ERole role) {
        log.info("getByRole by " + principal.getName() + " for role " + role);
        return ResponseEntity.ok(adherentServices.getByRole(role));
    }


    @GetMapping("/addAccord")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> addAccord(Authentication principal, @PathParam("adherentId") Long adherentId, @PathParam("nomAccord") String nomAccord) {
        log.info("addAccord by " + principal.getName() + " " + nomAccord + " for adherent id " + adherentId);
        adherentServices.addModification(principal.getName(), adherentId, "Ajout de l'accord " + nomAccord + " pour l'adhérent");
        return ResponseEntity.ok(adherentServices.addAccord(adherentId, nomAccord));
    }

    @GetMapping("/removeAccord")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> removeAccord(Authentication principal, @PathParam("adherentId") Long adherentId, @PathParam("nomAccord") String nomAccord) {
        log.info("removeAccord by " + principal.getName() + " " + nomAccord + " for adherent id " + adherentId);
        adherentServices.addModification(principal.getName(), adherentId, "Suppression de l'accord " + nomAccord + " pour l'adhérent");
        return ResponseEntity.ok(adherentServices.removeAccord(adherentId, nomAccord));
    }

}
