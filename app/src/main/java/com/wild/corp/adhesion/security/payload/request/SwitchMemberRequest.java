package com.wild.corp.adhesion.security.payload.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record SwitchMemberRequest(@NotNull @Positive Long adherentId, boolean rememberSession,
                                  @Size(max = 255) String password) {}
