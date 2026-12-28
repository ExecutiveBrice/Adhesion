package com.wild.corp.adhesion.models.resources;

import com.wild.corp.adhesion.models.ESeance;
import com.wild.corp.adhesion.models.Seance;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

public record SeanceCalendrierExterneResponse(
        Long id,
        String titre,
        ActiviteCalendrierResponse activite,
        @Schema(description = "Salle prévue pour cette séance. Vaut null si aucune salle n'est renseignée.", nullable = true)
        SalleConfiguration salle,
        String commentaire,
        LocalDateTime debut,
        LocalDateTime fin,
        ESeance etatSeance) {

    public static SeanceCalendrierExterneResponse from(Seance seance) {
        var salle = seance.getSalle();
        return new SeanceCalendrierExterneResponse(
                seance.getId(),
                SeanceCalendrierResponse.titreSeance(seance),
                ActiviteCalendrierResponse.from(seance.getActivite()),
                salle == null ? null : SalleConfiguration.from(salle),
                seance.getCommentaire(),
                seance.getDebut(),
                seance.getFin(),
                seance.getEtatSeance());
    }
}
