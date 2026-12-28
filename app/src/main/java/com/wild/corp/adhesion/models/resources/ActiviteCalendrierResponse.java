package com.wild.corp.adhesion.models.resources;

import com.wild.corp.adhesion.models.Activite;

public record ActiviteCalendrierResponse(Long id, String nom, String horaire, String lien) {

    public static ActiviteCalendrierResponse from(Activite activite) {
        return new ActiviteCalendrierResponse(activite.getId(), activite.getNom(), activite.getHoraire(), activite.getLien());
    }
}
