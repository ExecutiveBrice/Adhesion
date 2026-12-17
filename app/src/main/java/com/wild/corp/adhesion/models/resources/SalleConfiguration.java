package com.wild.corp.adhesion.models.resources;

import com.wild.corp.adhesion.models.Salle;

public record SalleConfiguration(
        Long id,
        String nom,
        String adresse,
        String couleur) {

    public static SalleConfiguration from(Salle salle) {
        return new SalleConfiguration(salle.getId(), salle.getNom(), salle.getAdresse(), salle.getCouleur());
    }
}
