package com.wild.corp.adhesion.models.resources;

import java.time.LocalDateTime;
import java.util.List;

public record EvenementMaterielRequest(String nom, String description, Long organisateurId,
        LocalDateTime debut, LocalDateTime fin, List<Reservation> materiels, Long salleId) {
    public record Reservation(Long materielId, Integer quantite) {}
}
