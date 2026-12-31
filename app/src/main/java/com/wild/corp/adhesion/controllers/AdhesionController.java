package com.wild.corp.adhesion.controllers;

import com.wild.corp.adhesion.security.SectionAccess;
import com.wild.corp.adhesion.models.Accord;
import com.wild.corp.adhesion.models.Adhesion;
import com.wild.corp.adhesion.models.Paiement;
import com.wild.corp.adhesion.services.AdhesionServices;
import com.wild.corp.adhesion.repository.SectionRepository;
import jakarta.transaction.Transactional;
import jakarta.websocket.server.PathParam;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;


import java.io.IOException;
import java.util.List;
import java.util.Set;

@CrossOrigin(origins = "*", maxAge = 3600)
@RestController
@RequestMapping("/adhesion")
@Slf4j
public class AdhesionController {

@Autowired
AdhesionServices adhesionServices;
@Autowired
SectionRepository sectionRepository;



	@GetMapping("/addAccord")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<?> addAccord(Authentication principal, @PathParam("inscriptionId") Long adhesionId, @PathParam("nomAccord") String nomAccord) {
		log.info("addAccord by " + principal.getName() + " for adhesion id "+adhesionId);
		adhesionServices.addModification(principal.getName(), adhesionId, "Ajout de l'accord "+nomAccord+" pour l'adhesion");
		return ResponseEntity.ok(adhesionServices.addAccord(adhesionId, nomAccord));
	}

	@GetMapping("/removeAccord")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<?> removeAccord(Authentication principal, @PathParam("inscriptionId") Long adhesionId, @PathParam("nomAccord") String nomAccord) {
		log.info("removeAccord by " + principal.getName() + " for adhesion id "+adhesionId);
		adhesionServices.addModification(principal.getName(), adhesionId, "Suppression de l'accord "+nomAccord+" pour l'adhesion");
		return ResponseEntity.ok(adhesionServices.removeAccord(adhesionId, nomAccord));
	}

	@GetMapping("/changeActivite")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<?> changeActivite(Authentication principal,@PathParam("inscriptionId") Long adhesionId, @PathParam("activiteId") Long activiteId) {
		log.info("changeActivite by " + principal.getName() + " for adhesion id "+adhesionId);
		adhesionServices.addModification(principal.getName(), adhesionId, "Changement pour l'activité "+activiteId);
		return ResponseEntity.ok(adhesionServices.changeActivite(adhesionId, activiteId));
	}

	@DeleteMapping("/deleteAdhesion")
	@PreAuthorize("hasRole('USER')")
	@Transactional
	public ResponseEntity<?> deleteAdhesion(Authentication principal,@RequestParam("adhesionId") Long adhesionId) {
		adhesionServices.requirePersonalMembershipAccess(principal, adhesionId);
		log.info("deleteAdhesion by " + principal.getName() + " for adhesion id "+adhesionId);
		adhesionServices.deleteAdhesion(adhesionId);
		return ResponseEntity.ok(adhesionId+" deleted");
	}

	@GetMapping("/updateDocumentsSecretariat")
	@PreAuthorize(SectionAccess.HAS_ASSIGNMENT)
	@Transactional
	public ResponseEntity<?> updateDocumentsSecretariat(Authentication principal,@RequestParam Long adhesionId, @RequestParam("statut") Boolean statut) {
		adhesionServices.requireMembershipManagement(principal, adhesionId);
		log.info("updateDocumentsSecretariat by " + principal.getName() + " for adhesion id "+adhesionId);
		adhesionServices.addModification(principal.getName(), adhesionId, "Mise a jour du statut documentaire de l'adhesion pour "+ statut);
		return ResponseEntity.ok(adhesionServices.updateDocumentsSecretariat(adhesionId, statut));
	}

	@GetMapping("/updatePaiementSecretariat")
	@PreAuthorize(SectionAccess.HAS_ASSIGNMENT)
	@Transactional
	public ResponseEntity<?> updatePaiementSecretariat(Authentication principal,@RequestParam Long adhesionId, @RequestParam("statut") Boolean statut) {
		adhesionServices.requireMembershipManagement(principal, adhesionId);
		log.info("updatePaiementSecretariat by " + principal.getName() + " for adhesion id "+adhesionId);
		adhesionServices.addModification(principal.getName(), adhesionId, "Mise a jour du statut du paiement de l'adhesion pour "+ statut);
		return ResponseEntity.ok(adhesionServices.updatePaiementSecretariat(adhesionId, statut));
	}

	@GetMapping("/updateFlag")
	@PreAuthorize(SectionAccess.HAS_ASSIGNMENT)
	@Transactional
	public ResponseEntity<?> updateFlag(Authentication principal,@RequestParam Long adhesionId, @RequestParam("statut") Boolean statut) {
		adhesionServices.requireMembershipManagement(principal, adhesionId);
		log.info("updateFlag by " + principal.getName() + " for adhesion id "+adhesionId);
		adhesionServices.addModification(principal.getName(), adhesionId,"Mise a jour du Flag d'alerte de l'adhesion pour "+ statut);
		return ResponseEntity.ok(adhesionServices.updateFlag(adhesionId, statut));
	}

	@PostMapping("/addVisite")
	@PreAuthorize(SectionAccess.HAS_ASSIGNMENT)
	@Transactional
	public ResponseEntity<?> addVisite(Authentication principal, @RequestParam Long adhesionId) {
		adhesionServices.requireMembershipManagement(principal, adhesionId);
		log.info("addVisite by " + principal.getName() + " for adhesion id "+adhesionId);
		return ResponseEntity.ok(adhesionServices.addVisite(principal.getName(), adhesionId));
	}

	@GetMapping("/enregistrerRemarque")
	@PreAuthorize(SectionAccess.HAS_ASSIGNMENT)
	@Transactional
	public ResponseEntity<?> enregistrerRemarque(Authentication principal,@RequestParam Long adhesionId, @RequestParam("remarqueSecretariat") String remarqueSecretariat) {
		adhesionServices.requireMembershipManagement(principal, adhesionId);
		log.info("enregistrerRemarque by " + principal.getName() + " for adhesion id "+adhesionId);
		adhesionServices.addModification(principal.getName(), adhesionId, "Mise a jour de la remarque de l'adhesion : "+ remarqueSecretariat);
		return ResponseEntity.ok(adhesionServices.enregistrerRemarque(adhesionId, remarqueSecretariat));
	}

	@GetMapping("/choisirStatut")
	@PreAuthorize(SectionAccess.HAS_ASSIGNMENT)
	@Transactional
	public ResponseEntity<?> choisirStatut(Authentication principal,@RequestParam Long adhesionId, @RequestParam("statutActuel") String statutActuel) {
		adhesionServices.requireMembershipManagement(principal, adhesionId);
		log.info("choisirStatut by " + principal.getName() + " for adhesion id "+adhesionId);
		adhesionServices.addModification(principal.getName(), adhesionId, "Mise a jour du statut de l'adhesion : "+ statutActuel);
		return ResponseEntity.ok(adhesionServices.choisirStatut(adhesionId, statutActuel));
	}

	@GetMapping("/all")
	@PreAuthorize(SectionAccess.HAS_ASSIGNMENT + " and hasAnyRole('BUREAU', 'MEMBRECA', 'ADMIN')")
	public ResponseEntity<?> getAllLite(Authentication principal) {
		log.info("getAllLite by " + principal.getName() );
		return ResponseEntity.ok(adhesionServices.getAllLite());
	}

	@GetMapping("/page")
	@PreAuthorize(SectionAccess.HAS_ASSIGNMENT + " and hasAnyRole('BUREAU', 'MEMBRECA', 'ADMIN')")
	public ResponseEntity<?> getPage(Authentication principal, @RequestParam(defaultValue = "Toutes") String sections,
			@RequestParam(defaultValue = "") Set<Long> sectionIds,
			@RequestParam(defaultValue = "") String search,
			@RequestParam(defaultValue = "") String status,
			@RequestParam(required = false) Boolean paymentValidated,
			@RequestParam(required = false) Boolean documentsValidated,
			@RequestParam(required = false) Boolean flagged,
			@PageableDefault(size = 20, sort = {"adherent.nom", "adherent.prenom"}) Pageable pageable) {
		log.info("getPage by " + principal.getName() + " for section " + sections);
		return ResponseEntity.ok(adhesionServices.getAllLite(sections, search, status, paymentValidated,
				documentsValidated, flagged, pageable, sectionIds.isEmpty() ? null : sectionIds));
	}

	@GetMapping("/managed/page")
	@PreAuthorize("isAuthenticated()")
	public ResponseEntity<?> getManagedPage(Authentication principal,
			@RequestParam(defaultValue = "Toutes") String sections,
			@RequestParam(name = "sectionIds", defaultValue = "") Set<Long> selectedSectionIds,
			@RequestParam(defaultValue = "") String search,
			@RequestParam(defaultValue = "") String status,
			@RequestParam(required = false) Boolean paymentValidated,
			@RequestParam(required = false) Boolean documentsValidated,
			@RequestParam(required = false) Boolean flagged,
			@PageableDefault(size = 20, sort = {"adherent.nom", "adherent.prenom"}) Pageable pageable) {
		var sectionIds = sectionRepository.findManagedByUsername(principal.getName()).stream()
				.map(section -> section.getId()).collect(java.util.stream.Collectors.toSet());
		if (sectionIds.isEmpty()) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
		if (!selectedSectionIds.isEmpty()) {
			sectionIds = sectionIds.stream().filter(selectedSectionIds::contains).collect(java.util.stream.Collectors.toSet());
		}
		return ResponseEntity.ok(adhesionServices.getAllLite(sections, search, status, paymentValidated,
				documentsValidated, flagged, pageable, sectionIds));
	}

	@GetMapping("/statuses")
	@PreAuthorize(SectionAccess.HAS_ASSIGNMENT + " and hasAnyRole('BUREAU', 'MEMBRECA', 'ADMIN')")
	public ResponseEntity<List<String>> getStatuses() {
		return ResponseEntity.ok(adhesionServices.getStatuses());
	}

	@GetMapping("/liteBysection")
	@PreAuthorize(SectionAccess.HAS_ASSIGNMENT + " and hasAnyRole('BUREAU', 'MEMBRECA', 'ADMIN')")
	public ResponseEntity<?> getLiteBySection(Authentication principal,@PathParam("sections") String sections) {
		log.info("getLiteBySection by " + principal.getName() + " for section "+sections);
		return ResponseEntity.ok(adhesionServices.getLiteBySection(sections));
	}

	@PostMapping("/save")
	@PreAuthorize("hasRole('USER')")
	public ResponseEntity<?> save(Authentication principal, @PathParam("adherentId") Long adherentId, @PathParam("activiteId") Long activiteId) {
		adhesionServices.requirePersonalRegistrationAccess(principal, adherentId);
		log.info("save by " + principal.getName() + " for adherent id "+adherentId + " and activite id " + activiteId);
		Adhesion adhesionsBDD = adhesionServices.save(principal, adherentId, activiteId);
		adhesionServices.addModification(principal.getName(), adhesionsBDD.getId(),"Enregistrement de la nouvelle adhesion pour l'adherent "+adherentId+" a l'activite "+activiteId);
		return ResponseEntity.ok(adhesionsBDD);
	}

	@PostMapping("/savePaiement")
	@PreAuthorize(SectionAccess.HAS_ASSIGNMENT)
	@Transactional
	public ResponseEntity<?> savePaiement(Authentication principal, @RequestParam Long adhesionId, @RequestBody Paiement paiement) {
		adhesionServices.requireMembershipManagement(principal, adhesionId);
		log.info("savePaiement by " + principal.getName() + " for paiement "+paiement.getMontant()+" and adhesion id "+adhesionId);
		adhesionServices.addModification(principal.getName(), adhesionId, "Enregistrement d'un nouveau paiement"+paiement.getMontant());
		return ResponseEntity.ok(adhesionServices.savePaiement(adhesionId, paiement));
	}

	@DeleteMapping("/deletePaiement")
	@PreAuthorize(SectionAccess.HAS_ASSIGNMENT + " and hasAnyRole('BUREAU', 'MEMBRECA', 'ADMIN')")
	@Transactional
	public ResponseEntity<?> deletePaiement(Authentication principal, @RequestParam Long adhesionId, @RequestParam("paiementId") Long paiementId) {
		adhesionServices.requireMembershipManagement(principal, adhesionId);
		log.info("deletePaiement by " + principal.getName() + " for paiement "+paiementId+" and adhesion id "+adhesionId);
		adhesionServices.addModification(principal.getName(), adhesionId,"Supression d'un paiement"+paiementId);
		adhesionServices.deletePaiement(adhesionId, paiementId);
		return ResponseEntity.ok(paiementId+" deleted");
	}

	@PostMapping("/saveSurclassement")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<?> saveSurclassement(Authentication principal, @PathParam("adhesionId") Long adhesionId, @PathParam("surClassementId") Long surClassementId) throws IOException {
		log.info("saveSurclassement by " + principal.getName() + " for activite "+surClassementId+" and adhesion id "+adhesionId);
		adhesionServices.addModification(principal.getName(), adhesionId,"Surclassement de l'adhesion vers un autre activité"+surClassementId);
		return ResponseEntity.ok(adhesionServices.saveSurclassement(adhesionId, surClassementId));
	}

	@DeleteMapping("/deleteSurclassement")
	@PreAuthorize("hasRole('BUREAU') or hasRole('MEMBRECA') or hasRole('ADMIN')")
	public ResponseEntity<?> deleteSurclassement(Authentication principal, @PathParam("adhesionId") Long adhesionId) {
		log.info("deleteSurclassement by " + principal.getName() +" and adhesion id "+adhesionId);
		adhesionServices.addModification(principal.getName(), adhesionId,"Supression du surclassement de l'adhesion");
		adhesionServices.deleteSurclassement(adhesionId);
		return ResponseEntity.ok("Surclassement deleted");
	}

	@PutMapping("/updateDejaLicencie")
	@PreAuthorize("hasRole('USER')")
	@Transactional
	public ResponseEntity<?> updateDejaLicencie(Authentication principal,@RequestParam("adhesionId") Long adhesionId, @RequestParam("dejaLicencie") boolean dejaLicencie) {
		adhesionServices.requirePersonalMembershipAccess(principal, adhesionId);
		log.info("updateDejaLicencie by " + principal.getName() + " for dejalicencie "+dejaLicencie+" adhesion id "+adhesionId);
		adhesionServices.addModification(principal.getName(), adhesionId, "Modification du déjaLicencié à "+dejaLicencie);
		return ResponseEntity.ok(adhesionServices.updateDejaLicencie(dejaLicencie, adhesionId));
	}


	@PostMapping("/validation")
	@PreAuthorize("hasRole('USER')")
	@Transactional
	public ResponseEntity<?> validation(Authentication principal, @RequestParam("adhesionId") Long adhesionId, @RequestBody List<Accord> accords) {
		adhesionServices.requirePersonalMembershipAccess(principal, adhesionId);
		log.info("validation by " + principal.getName() + " for adhesion id "+adhesionId);
		adhesionServices.addModification(principal.getName(), adhesionId, "Validation de la demande d'adhesion par l'adhérent "+accords.stream().map(accord -> "["+accord.getTitle()+":"+accord.getEtat()+"]").toList());
		return ResponseEntity.ok(adhesionServices.validation(accords, adhesionId));
	}
}
