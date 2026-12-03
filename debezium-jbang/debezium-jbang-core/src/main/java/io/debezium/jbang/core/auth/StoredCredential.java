/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.jbang.core.auth;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import io.quarkus.runtime.annotations.RegisterForReflection;

/**
 * What is persisted for one platform address.
 * <p>
 * The refresh token only — the access token is short-lived and stays in memory. {@code issuer} and
 * {@code clientId} travel with it so that {@code auth status}, {@code auth logout} and every silent
 * refresh work without the user repeating {@code --issuer} on each invocation.
 * <p>
 * {@code refreshTokenType} records the {@code typ} claim at login time: {@code Offline} means the
 * realm actually granted {@code offline_access} and the session will outlive the SSO idle timeout.
 * {@code Refresh} means it will not, which is worth seeing in {@code auth status} before a demo
 * rather than discovering the next morning.
 */
@RegisterForReflection
@JsonIgnoreProperties(ignoreUnknown = true)
public record StoredCredential(
        @JsonProperty("issuer") String issuer,
        @JsonProperty("clientId") String clientId,
        @JsonProperty("refreshToken") String refreshToken,
        @JsonProperty("subject") String subject,
        @JsonProperty("refreshTokenType") String refreshTokenType,
        @JsonProperty("obtainedAt") String obtainedAt) {

    /**
     * What a successful login leaves to store.
     * <p>
     * A refresh token is required: without one the session would end with the access token, and
     * every later command would fail. The identity and the token type are read for display only, so
     * they are simply absent when a token is not a JWT.
     */
    public static StoredCredential fromLogin(String issuer, String clientId, TokenSet tokens) {
        if (tokens.refreshToken() == null || tokens.refreshToken().isBlank()) {
            throw new AuthException("The issuer sent no refresh token, so the session cannot be kept. Check that client '"
                    + clientId + "' may use refresh tokens and that the requested scope is granted.");
        }
        return new StoredCredential(
                issuer,
                clientId,
                tokens.refreshToken(),
                Jwt.read(tokens.accessToken()).map(Jwt::subjectLabel).orElse(null),
                Jwt.read(tokens.refreshToken()).flatMap(Jwt::type).orElse(null),
                Instant.now().toString());
    }
}
