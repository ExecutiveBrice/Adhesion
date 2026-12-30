package com.wild.corp.adhesion.controllers;

import com.wild.corp.adhesion.models.Adherent;
import com.wild.corp.adhesion.models.User;
import com.wild.corp.adhesion.models.UserDetails;
import com.wild.corp.adhesion.security.jwt.SurrogateAuthenticationToken;
import com.wild.corp.adhesion.services.SurrogateService;
import com.wild.corp.adhesion.services.UserServices;
import com.wild.corp.adhesion.services.PasswordResetService;
import com.wild.corp.adhesion.services.PwaSessionService;
import com.wild.corp.adhesion.services.TribuSessionService;
import com.wild.corp.adhesion.security.payload.request.SwitchMemberRequest;
import org.springframework.http.CacheControl;
import com.wild.corp.adhesion.security.payload.request.RefreshSessionRequest;
import com.wild.corp.adhesion.security.jwt.JwtUtils;
import com.wild.corp.adhesion.security.payload.request.LoginRequest;
import com.wild.corp.adhesion.security.payload.request.PasswordResetConfirmRequest;
import com.wild.corp.adhesion.security.payload.request.PasswordResetRequest;
import com.wild.corp.adhesion.security.payload.request.SignupRequest;
import com.wild.corp.adhesion.security.payload.response.JwtResponse;
import com.wild.corp.adhesion.security.payload.response.MessageResponse;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.websocket.server.PathParam;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@CrossOrigin(origins = "*", maxAge = 3600)
@RestController
@RequestMapping("/auth")
public class AuthController {
	@Autowired
	AuthenticationManager authenticationManager;
	@Autowired
	UserServices userServices;
	@Autowired
	PasswordResetService passwordResetService;
	@Autowired
	JwtUtils jwtUtils;
	@Autowired
	SurrogateService surrogateService;
	@Autowired
	PwaSessionService pwaSessionService;
	@Autowired
	TribuSessionService tribuSessionService;

	@PostMapping("/switch-member")
	@PreAuthorize("hasRole('USER')")
	public ResponseEntity<JwtResponse> switchMember(
			@Valid @RequestBody SwitchMemberRequest request, Authentication authentication) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(tribuSessionService.switchMember((UserDetails) authentication.getPrincipal(),
						request.adherentId(), request.rememberSession(), request.password()));
	}

	@ApiResponses(value = {
			@ApiResponse(
					responseCode = "200",
					description = "successful operation",
					content = @Content(mediaType = "application/json", schema = @Schema(implementation = JwtResponse.class))
			),
	})
	@PostMapping("/signin")
	public ResponseEntity<JwtResponse> authenticateUser(@Valid @RequestBody LoginRequest loginRequest) {

		Authentication authentication = authenticationManager.authenticate(
				new UsernamePasswordAuthenticationToken(loginRequest.getUsername().toLowerCase(), loginRequest.getPassword()));

		SecurityContextHolder.getContext().setAuthentication(authentication);
		String jwt = jwtUtils.generateJwtToken(authentication);

		UserDetails userDetails = (UserDetails) authentication.getPrincipal();
		List<String> roles = userDetails.getAuthorities().stream()
				.map(item -> item.getAuthority())
				.collect(Collectors.toList());

		JwtResponse response = new JwtResponse(jwt,
				userDetails.getId(),
				userDetails.getUsername().toLowerCase(),
				userDetails.isEnabled(),
				roles);
		if (loginRequest.isRememberSession()) {
			response.setRefreshToken(pwaSessionService.issue(userDetails));
		}
		return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore()).body(response);
	}

	@PostMapping("/refresh")
	public ResponseEntity<JwtResponse> refreshSession(@Valid @RequestBody RefreshSessionRequest request) {
		return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
				.body(pwaSessionService.refresh(request.refreshToken()));
	}

	@PostMapping("/signout")
	public ResponseEntity<Void> signOut(@Valid @RequestBody RefreshSessionRequest request) {
		pwaSessionService.revoke(request.refreshToken());
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/reinitPassword")
	public ResponseEntity<MessageResponse> reinitPassword(@RequestBody PasswordResetRequest request,
													 HttpServletRequest servletRequest) {
		try {
			passwordResetService.request(request.username(), servletRequest.getRemoteAddr());
		} catch (RuntimeException exception) {
			log.error("La demande de réinitialisation n'a pas pu être traitée", exception);
		}
		return ResponseEntity.status(HttpStatus.ACCEPTED)
				.body(new MessageResponse("Si un compte correspond à cette adresse, un e-mail de réinitialisation sera envoyé."));
	}

	@PostMapping("/signup")
	public ResponseEntity<?> registerUser(@Valid @RequestBody SignupRequest signUpRequest) {
		signUpRequest.setUsername(signUpRequest.getUsername().toLowerCase());
		if (userServices.existsByEmail(signUpRequest.getUsername())) {
			return ResponseEntity
					.badRequest()
					.body(new MessageResponse("Erreur: cet e-mail est déjà utilisé"));
		}
		userServices.createNewUser(signUpRequest.getUsername(),
				signUpRequest.getPassword());
		return ResponseEntity.ok(new MessageResponse("User registered successfully!"));
	}

	@PostMapping("/signupAnonymous")
	@PreAuthorize("hasAnyRole('SECRETAIRE', 'ADMIN')")
	public ResponseEntity<?> signupAnonymous(@PathParam("email") String email) {
		if (userServices.existsByEmail(email.toLowerCase())) {
			return ResponseEntity
					.badRequest()
					.body(new MessageResponse("Erreur: cet e-mail est déjà utilisé"));
		}
		Adherent uuid = userServices.createUserAnonymous(email.toLowerCase());
		return ResponseEntity.ok(uuid);
	}


	@GetMapping("/confirmEmail/{confirmationToken}")
	public ResponseEntity<?> confirmEmail(@PathVariable String confirmationToken) throws Exception {
		userServices.confirmEmailAnswer(confirmationToken);
		return ResponseEntity.ok("Votre e-mail à bien été confirmée");
	}

//	@GetMapping("/testPassword")
//	public ResponseEntity<?> changeTestPassword() {
//		userServices.changeTestPassword();
//		return ResponseEntity.ok("Réinitialisation du mot de passe de test réussie");
//	}

	@PostMapping("/changePassword")
	public ResponseEntity<MessageResponse> changePassword(
			@Valid @RequestBody PasswordResetConfirmRequest request) {
		passwordResetService.confirm(request.token(), request.password());
		return ResponseEntity.ok(new MessageResponse("Réinitialisation du mot de passe réussie"));
	}





	@PostMapping("/impersonate/{username}")
	@PreAuthorize("hasRole('ADMIN')")
	public ResponseEntity<?> impersonate(@PathVariable String username, Authentication currentAuth) {
		log.warn("AUDIT action=impersonate actor={} target={}", currentAuth.getName(), username);
		Authentication surrogateAuth = surrogateService.impersonate(currentAuth, username);
		SecurityContextHolder.getContext().setAuthentication(surrogateAuth);
		String jwt = jwtUtils.generateJwtToken(surrogateAuth);

		UserDetails userDetails = (UserDetails) surrogateAuth.getPrincipal();
		List<String> roles = userDetails.getAuthorities().stream()
				.map(item -> item.getAuthority())
				.collect(Collectors.toList());

		return ResponseEntity.ok(new JwtResponse(jwt,
				userDetails.getId(),
				userDetails.getUsername().toLowerCase(),
				userDetails.isEnabled(),
				roles));
	}

	@PostMapping("/impersonate/stop")
	@PreAuthorize("hasRole('ADMIN')")
	public String stopImpersonation(Authentication currentAuth) {
		if (currentAuth instanceof SurrogateAuthenticationToken sat) {
			Authentication real = (Authentication) sat.getRealPrincipal();
			SecurityContextHolder.getContext().setAuthentication(real);
			return "Retour à " + real.getName();
		}
		return "Aucune impersonation active.";
	}
}
