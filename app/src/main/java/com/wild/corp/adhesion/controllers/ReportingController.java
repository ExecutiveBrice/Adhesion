package com.wild.corp.adhesion.controllers;

import com.wild.corp.adhesion.security.SectionAccess;
import com.wild.corp.adhesion.services.ReportingService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@CrossOrigin(origins = "*", maxAge = 3600)
@RestController
@RequestMapping("/reporting")
@PreAuthorize("hasRole('MEMBRECA')")
public class ReportingController {

	@Autowired
	ReportingService reportingService;

	@GetMapping("/adhesionsExport")
	@PreAuthorize("hasRole('MEMBRECA') and " + SectionAccess.HAS_ASSIGNMENT)
	public ResponseEntity<?> getAdhesionsExport() {
		return ResponseEntity.ok(reportingService.getAdhesionsExport());
	}

	@GetMapping("/getAllBasket")
	public ResponseEntity<?> getAllBasket() {
		return ResponseEntity.ok(reportingService.getAllActiviteBasket());
	}

	@GetMapping("/getAllGeneral")
	public ResponseEntity<?> getAllGeneral() {
		return ResponseEntity.ok(reportingService.getAllActiviteGeneral());
	}

	@GetMapping("/getAllAdhesions")
	public ResponseEntity<?> getAllAdhesions() {
		LocalDate debut = LocalDate.of(2026,05,01);

		return ResponseEntity.ok(reportingService.getAllAdhesions(debut, LocalDate.now()));
	}

}
