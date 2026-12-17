package com.wild.corp.adhesion.security;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.function.Supplier;

public final class CalendrierApiKeyAuthorization implements AuthorizationManager<RequestAuthorizationContext> {

    public static final String BASE_PATH = "/externe/v1";
    public static final String SEANCES = "/seances";
    public static final String ACTIVITES = "/activites";
    public static final String SALLES = "/salles";
    public static final List<String> PATHS = List.of(BASE_PATH + SEANCES, BASE_PATH + ACTIVITES, BASE_PATH + SALLES);
    public static final String HEADER = "X-API-Key";

    private final byte[] expectedKey;

    CalendrierApiKeyAuthorization(String apiKey) {
        expectedKey = apiKey.isBlank() ? new byte[0] : apiKey.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public AuthorizationDecision authorize(Supplier<? extends Authentication> authentication,
                                           RequestAuthorizationContext context) {
        var headers = context.getRequest().getHeaders(HEADER);
        byte[] suppliedKey = headers.hasMoreElements()
                ? headers.nextElement().getBytes(StandardCharsets.UTF_8)
                : new byte[0];
        if (expectedKey.length == 0 || headers.hasMoreElements() || !MessageDigest.isEqual(expectedKey, suppliedKey)) {
            throw new BadCredentialsException("Clé d'API manquante ou invalide");
        }
        return new AuthorizationDecision(true);
    }
}
