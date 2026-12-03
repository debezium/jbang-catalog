/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.jbang.core.auth;

import java.time.Instant;

import io.quarkus.oidc.client.Tokens;

/**
 * A token endpoint success response.
 * <p>
 * Kept as a record of plain values rather than passing the client's {@link Tokens} around, so that
 * the commands and their tests do not have to know which library made the request.
 */
public record TokenSet(String accessToken, String refreshToken, String scope, Instant expiresAt) {

    /** Refresh this far before actual expiry, so a request in flight cannot cross the boundary. */
    private static final long LEEWAY_SECONDS = 30;

    static TokenSet from(Tokens tokens) {
        if (tokens.getAccessToken() == null) {
            throw new AuthException("Token response contained no access_token");
        }
        // Absent when the server sent no expires_in and the access token carries no exp claim. That
        // is not the same as a token that expires now — the server did not say, so we must not
        // treat it as stale.
        Long expiresAt = tokens.getAccessTokenExpiresAt();
        return new TokenSet(
                tokens.getAccessToken(),
                tokens.getRefreshToken(),
                tokens.get("scope"),
                expiresAt == null ? null : Instant.ofEpochSecond(expiresAt));
    }

    public boolean isExpired() {
        return expiresAt != null && Instant.now().plusSeconds(LEEWAY_SECONDS).isAfter(expiresAt);
    }
}
