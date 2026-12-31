package com.wild.corp.adhesion.models.resources;

import com.wild.corp.adhesion.models.Activite;
import com.wild.corp.adhesion.models.Section;

public record ActiviteCatalogue(Long id, String nom, Section section, String horaire, Integer ageMin,
                                Integer ageMax, String genre, Boolean reinscription, Boolean globaleSpecifique,
                                boolean complete) {

    public static ActiviteCatalogue from(Activite activite) {
        return new ActiviteCatalogue(activite.getId(), activite.getNom(), activite.getSection(),
                activite.getHoraire(), activite.getAgeMin(), activite.getAgeMax(), activite.getGenre(),
                activite.getReinscription(), activite.getGlobaleSpecifique(), activite.isComplete());
    }
}
