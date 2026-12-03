/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.jbang.core.auth;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;

import tools.jackson.databind.JsonNode;

/**
 * Reads claims out of a JWT payload without verifying the signature.
 * <p>
 * That is correct here and not a shortcut: the CLI is not a resource server. The conductor validates
 * signature, issuer and expiry. The CLI only needs the claims for display ({@code auth status}) and
 * to know when to refresh proactively. Since nothing is verified, no JWT library is needed either:
 * the payload is the second of three BASE64URL parts (RFC 7519 §3, RFC 7515 §7.1).
 */
public final class Jwt {

    private static final String TYPE = "typ";
    private static final String EMAIL = "email";
    private static final String PREFERRED_USERNAME = "preferred_username";
    private static final String SUBJECT = "sub";
    private static final String EXPIRATION_TIME = "exp";

    private final JsonNode claims;

    private Jwt(JsonNode claims) {
        this.claims = claims;
    }

    /**
     * For a token that may be a JWT or not: OAuth does not say what an access token or a refresh
     * token looks like, and some issuers hand out opaque ones.
     *
     * @return empty when the token is not a JWT
     */
    public static Optional<Jwt> read(String token) {
        try {
            return Optional.of(parse(token));
        }
        catch (AuthException e) {
            return Optional.empty();
        }
    }

    public static Jwt parse(String token) {
        if (token == null || token.isBlank()) {
            throw new AuthException("Cannot read an empty token");
        }
        // The limit keeps an empty signature part, so "a.b." still counts three.
        String[] parts = token.split("\\.", -1);
        if (parts.length != 3) {
            throw new AuthException("Token is not a JWT: expected three parts separated by dots, found " + parts.length);
        }
        String payload;
        try {
            payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        }
        catch (IllegalArgumentException e) {
            throw new AuthException("Token is not a JWT: the payload is not BASE64URL", e);
        }
        JsonNode claims = OidcHttp.parse(payload);
        if (claims == null) {
            throw new AuthException("Token is not a JWT: the payload is not a JSON object");
        }
        return new Jwt(claims);
    }

    /**
     * Empty rather than throwing, since every claim read here is optional. A claim that is present
     * but not a string is, for the identity and type claims read here, the same situation as absent,
     * and not worth failing a status display over.
     */
    public Optional<String> claim(String name) {
        return Optional.ofNullable(OidcHttp.text(claims, name));
    }

    public Optional<Instant> expiresAt() {
        JsonNode expiry = claims.get(EXPIRATION_TIME);
        // RFC 7519 §2: a NumericDate is a number of seconds, and may have a fraction.
        return expiry != null && expiry.isNumber()
                ? Optional.of(Instant.ofEpochSecond(expiry.longValue()))
                : Optional.empty();
    }

    /**
     * The {@code typ} claim, which on a Keycloak refresh token distinguishes {@code Offline} from
     * {@code Refresh}. Only an {@code Offline} token survives the realm's SSO idle timeout, so this
     * is what proves {@code offline_access} was actually granted rather than merely requested.
     */
    public Optional<String> type() {
        return claim(TYPE);
    }

    /** Best available human identity, in descending order of usefulness. Null when the token names nobody. */
    public String subjectLabel() {
        return claim(EMAIL)
                .or(() -> claim(PREFERRED_USERNAME))
                .orElseGet(() -> claim(SUBJECT).orElse(null));
    }
}
