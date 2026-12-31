package com.wild.corp.adhesion.controllers;

import com.wild.corp.adhesion.models.ERole;
import com.wild.corp.adhesion.models.Adherent;
import com.wild.corp.adhesion.models.Adhesion;
import com.wild.corp.adhesion.models.Presence;
import com.wild.corp.adhesion.models.Seance;
import com.wild.corp.adhesion.models.User;
import com.wild.corp.adhesion.repository.AdherentRepository;
import com.wild.corp.adhesion.repository.SeanceRepository;
import com.wild.corp.adhesion.security.SectionAccess;
import com.wild.corp.adhesion.services.AdhesionServices;
import com.wild.corp.adhesion.services.UserServices;
import com.wild.corp.adhesion.services.PresenceServices;
import com.wild.corp.adhesion.services.SeanceServices;
import com.wild.corp.adhesion.models.resources.AjoutAdherentSeanceRequest;
import com.wild.corp.adhesion.models.resources.CommentaireSeanceRequest;
import com.wild.corp.adhesion.models.resources.PresenceSeanceResponse;
import com.wild.corp.adhesion.models.resources.SeanceDuJourResponse;
import com.wild.corp.adhesion.models.resources.PresenceUpdateRequest;
import com.wild.corp.adhesion.utils.Status;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.websocket.server.PathParam;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;

@CrossOrigin(origins = "*", maxAge = 3600)
@RestController
@RequestMapping("/user")
@Slf4j
public class UserController {

@Autowired
UserServices userServices;
@Autowired
PresenceServices presenceServices;
@Autowired
SeanceServices seanceServices;

@Autowired
AdhesionServices adhesionServices;

@Autowired
SeanceRepository seanceRepository;

	@Autowired
	AdherentRepository adherentRepository;


	@GetMapping("/evenementsDuJour")
	@PreAuthorize("isAuthenticated()")
	public ResponseEntity<?> getSeancesDuJour(Authentication principal) {
		log.info("getAllCours by " + principal.getName() );
		return ResponseEntity.ok(userServices.getSeancesDuJourForUser(principal.getName()));
	}

	@GetMapping("/referentActivite")
	@PreAuthorize("isAuthenticated()")
	public ResponseEntity<Boolean> isReferentActivite(Authentication principal) {
		return ResponseEntity.ok(userServices.isReferentActivite(principal.getName()));
	}

	@GetMapping("/sections/evenements")
	@PreAuthorize(SectionAccess.HAS_ASSIGNMENT)
	public ResponseEntity<?> getSeancesDuJourPourLesSections(
			@RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) LocalDate date,
			Authentication principal) {
		return ResponseEntity.ok(userServices.getSeancesDuJourForSections(date, principal.getName(), isAdmin(principal)));
	}

	@GetMapping("/sections/evenements/{seanceId}/presences")
	@PreAuthorize(SectionAccess.HAS_ASSIGNMENT)
	@Transactional
	public ResponseEntity<?> getPresencesPourLesSections(@PathVariable Long seanceId, Authentication principal) {
		return ResponseEntity.ok(presenceServices.getPresencesForSession(requireSectionSession(seanceId, principal)));
	}

	@PatchMapping("/sections/evenements/{seanceId}/presences/{presenceId}")
	@PreAuthorize(SectionAccess.HAS_ASSIGNMENT)
	@Transactional
	public ResponseEntity<?> updatePresencePourLesSections(@PathVariable Long seanceId, @PathVariable Long presenceId,
			@RequestBody PresenceUpdateRequest request, Authentication principal) {
		return ResponseEntity.ok(presenceServices.updatePresenceForSession(
				requireSectionSession(seanceId, principal), presenceId, request.presence()));
	}

	@PatchMapping("/sections/evenements/{seanceId}/commentaire")
	@PreAuthorize(SectionAccess.HAS_ASSIGNMENT)
	@Transactional
	public ResponseEntity<?> updateCommentairePourLesSections(@PathVariable Long seanceId,
			@RequestBody CommentaireSeanceRequest request, Authentication principal) {
		return ResponseEntity.ok(SeanceDuJourResponse.from(
				seanceServices.updateCommentaire(requireSectionSession(seanceId, principal), request.commentaire())));
	}

	private Seance requireSectionSession(Long seanceId, Authentication principal) {
		var seance = isAdmin(principal) ? seanceRepository.findById(seanceId)
				: seanceRepository.findByIdAndManagedSection(seanceId, principal.getName());
		return seance.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Événement introuvable"));
	}

	private boolean isAdmin(Authentication principal) {
		return principal.getAuthorities().stream()
				.anyMatch(authority -> authority.getAuthority().equals("ROLE_ADMIN"));
	}

	@GetMapping("/evenements/{seanceId}/presences")
	@PreAuthorize("isAuthenticated()")
	public ResponseEntity<?> getPresences(@PathVariable Long seanceId, Authentication principal) {
		return ResponseEntity.ok(presenceServices.getPresences(seanceId, principal.getName()));
	}

	@PatchMapping("/evenements/{seanceId}/presences/{presenceId}")
	@PreAuthorize("isAuthenticated()")
	public ResponseEntity<?> updatePresence(@PathVariable Long seanceId, @PathVariable Long presenceId,
			@RequestBody PresenceUpdateRequest request, Authentication principal) {
		return ResponseEntity.ok(presenceServices.updatePresence(seanceId, presenceId, request.presence(), principal.getName()));
	}

	@PatchMapping("/evenements/{seanceId}/commentaire")
	@PreAuthorize("isAuthenticated()")
	public ResponseEntity<?> updateCommentaire(@PathVariable Long seanceId,
			@RequestBody CommentaireSeanceRequest request, Authentication principal) {
		return ResponseEntity.ok(SeanceDuJourResponse.from(
				seanceServices.updateCommentaireForManager(seanceId, request.commentaire(), principal.getName())));
	}

	@PostMapping("/evenements/{seanceId}/adherents")
	@PreAuthorize("isAuthenticated()")
	@Transactional
	public ResponseEntity<PresenceSeanceResponse> ajouterNouvelAdherent(
			@PathVariable Long seanceId,
			@Valid @RequestBody AjoutAdherentSeanceRequest request,
			Authentication principal) {
		String email = request.email().trim().toLowerCase();
		Seance seance = seanceRepository.findByIdAndManagerUsername(seanceId, principal.getName())
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Événement introuvable"));
		if (userServices.existsByEmail(email)) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "Cette adresse e-mail est déjà utilisée");
		}

		Adherent adherent = userServices.createUserAnonymous(email);
		Adhesion adhesion = adhesionServices.save(principal::getName, adherent.getId(), seance.getActivite().getId());
		// Un ajout depuis un événement doit toujours rester à compléter par l'adhérent,
		// y compris lorsque l'activité est complète.
		adhesion = adhesionServices.choisirStatut(adhesion.getId(), Status.ATTENTE_ADHERENT.label);
		Presence presence = presenceServices.addPresenceForSeance(adhesion, seance, true);
		adhesionServices.addModification(principal.getName(), adhesion.getId(), "Ajout à l’événement " + seanceId);
		return ResponseEntity.status(HttpStatus.CREATED).body(PresenceSeanceResponse.from(presence));
	}


	@GetMapping("/connecteduser")
	@PreAuthorize("hasRole('USER')")
	public ResponseEntity<?> getConnectedUser(Authentication Authentication) {
		User user = userServices.findByEmail(Authentication.getName());
		return ResponseEntity.ok(user);
	}

	@ApiResponses(value = {
			@ApiResponse(
					responseCode = "200",
					description = "successful operation",
					content = @Content(mediaType = "application/json", schema = @Schema(implementation = User.class))
			),
	})
	@GetMapping("/getUserByMail")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<User> getUserByMail(@PathParam("userId") String userEmail) {
		User user = userServices.findByEmail(userEmail);
		return ResponseEntity.ok(user);
	}

	@PostMapping("/grantUser")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<?> grantUser(@RequestBody String role, @RequestParam("userEmail") String userEmail) {
		ERole requestedRole = assignableRole(role);
		return ResponseEntity.ok(userServices.grantUser(requestedRole, userServices.findByEmail(userEmail)));
	}

	@PostMapping("/unGrantUser")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<?> unGrantUser(@RequestBody String role, @RequestParam("userEmail") String userEmail) {
		ERole requestedRole = assignableRole(role);
		return ResponseEntity.ok(userServices.unGrantUser(requestedRole, userServices.findByEmail(userEmail)));
	}

	private ERole assignableRole(String role) {
		ERole requestedRole;
		try {
			requestedRole = ERole.valueOf(role);
		} catch (IllegalArgumentException exception) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rôle inconnu");
		}
		if (requestedRole == ERole.ROLE_USER) {
			throw new AccessDeniedException("Attribution de ce rôle interdite");
		}
		return requestedRole;
	}

	@GetMapping("/allLite")
	@PreAuthorize("hasRole('MODERATOR') or hasRole('BUREAU') or hasRole('MEMBRECA') or hasRole('ADMIN')")
	public ResponseEntity<?> getAllLite() {
		return ResponseEntity.ok(userServices.getAllLite());
	}


}
