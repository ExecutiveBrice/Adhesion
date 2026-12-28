package com.wild.corp.adhesion.models.resources;

import java.time.LocalDateTime;

public record EvenementMaterielResponse(Long id, String nom, String description, String organisateur,
        LocalDateTime debut, LocalDateTime fin) {}
