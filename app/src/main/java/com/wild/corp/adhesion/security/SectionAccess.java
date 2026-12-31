package com.wild.corp.adhesion.security;

public final class SectionAccess {

    public static final String HAS_ASSIGNMENT =
            "isAuthenticated() and @sectionRepository.existsByReferents_Username(authentication.name)";

    private SectionAccess() { }
}
