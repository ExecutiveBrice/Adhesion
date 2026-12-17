package com.wild.corp.adhesion.controllers;

import com.wild.corp.adhesion.models.resources.SalleConfiguration;
import com.wild.corp.adhesion.models.resources.SeanceCalendrierExterneResponse;
import com.wild.corp.adhesion.security.CalendrierApiKeyAuthorization;
import com.wild.corp.adhesion.services.ActiviteServices;
import com.wild.corp.adhesion.services.SalleConfigurationServices;
import com.wild.corp.adhesion.services.SeanceServices;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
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
@RequestMapping(path = CalendrierApiKeyAuthorization.BASE_PATH, produces = MediaType.APPLICATION_JSON_VALUE)
@SecurityRequirement(name = "calendrierApiKey")
@ApiResponse(responseCode = "401", description = "Clé d'API manquante ou invalide")
public class CalendrierExterneController {

    private final SeanceServices seanceServices;
    private final ActiviteServices activiteServices;
    private final SalleConfigurationServices salleConfigurationServices;

    public CalendrierExterneController(SeanceServices seanceServices, ActiviteServices activiteServices,
                                       SalleConfigurationServices salleConfigurationServices) {
        this.seanceServices = seanceServices;
        this.activiteServices = activiteServices;
        this.salleConfigurationServices = salleConfigurationServices;
    }

    @Operation(summary = "Consulter les séances entre deux dates incluses",
            description = "L'écart maximal entre les dates est de 370 jours. Une période sans séances renvoie un tableau vide. "
                    + "Utiliser activite.nom et salle.id pour filtrer les séances à partir des listes d'activités et de salles.")
    @ApiResponse(responseCode = "200", description = "Séances de la période demandée")
    @ApiResponse(responseCode = "400", description = "Dates manquantes ou période invalide")
    @GetMapping(CalendrierApiKeyAuthorization.SEANCES)
    public List<SeanceCalendrierExterneResponse> getSeances(
            @Parameter(description = "Premier jour de la période", example = "2026-09-01")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateDebut,
            @Parameter(description = "Dernier jour de la période", example = "2026-09-30")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFin) {
        return seanceServices.getCalendrierExterne(dateDebut, dateFin);
    }

    @Operation(summary = "Lister les noms d'activités distincts",
            description = "Chaque nom correspond au champ activite.nom des séances. Les noms vides sont ignorés.")
    @ApiResponse(responseCode = "200", description = "Tableau de noms d'activités uniques, triés par nom")
    @GetMapping(CalendrierApiKeyAuthorization.ACTIVITES)
    public List<String> getNomsActivites() {
        return activiteServices.getNomsDistincts();
    }

    @Operation(summary = "Lister les salles du calendrier")
    @ApiResponse(responseCode = "200", description = "Salles triées par nom")
    @GetMapping(CalendrierApiKeyAuthorization.SALLES)
    public List<SalleConfiguration> getSalles() {
        return salleConfigurationServices.getAll();
    }
}
