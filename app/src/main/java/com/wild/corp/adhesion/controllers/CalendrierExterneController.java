package com.wild.corp.adhesion.controllers;

import com.wild.corp.adhesion.models.resources.SeanceCalendrierResponse;
import com.wild.corp.adhesion.security.CalendrierApiKeyAuthorization;
import com.wild.corp.adhesion.services.SeanceServices;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping(CalendrierApiKeyAuthorization.PATH)
public class CalendrierExterneController {

    private final SeanceServices seanceServices;

    public CalendrierExterneController(SeanceServices seanceServices) {
        this.seanceServices = seanceServices;
    }

    @Operation(summary = "Consulter les séances entre deux dates incluses",
            security = @SecurityRequirement(name = "calendrierApiKey"))
    @ApiResponse(responseCode = "200", description = "Séances de la période demandée")
    @ApiResponse(responseCode = "400", description = "Dates manquantes ou période invalide")
    @ApiResponse(responseCode = "401", description = "Clé d'API manquante ou invalide")
    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public List<SeanceCalendrierResponse> getSeances(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateDebut,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFin) {
        return seanceServices.getCalendrier(dateDebut, dateFin);
    }
}
