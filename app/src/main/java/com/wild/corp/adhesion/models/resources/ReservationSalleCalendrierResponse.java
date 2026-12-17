package com.wild.corp.adhesion.models.resources;

import java.time.LocalDateTime;

public record ReservationSalleCalendrierResponse(Long id, String titre, LocalDateTime debut,
        LocalDateTime fin, String lieu, String adresseSalle, String couleurSalle) {}
