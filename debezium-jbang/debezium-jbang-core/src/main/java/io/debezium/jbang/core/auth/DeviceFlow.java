/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.jbang.core.auth;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

import tools.jackson.databind.JsonNode;

/**
 * The OAuth 2.0 device authorization grant (RFC 8628).
 * <p>
 * The device authorization request is posted by hand, because {@code quarkus-oidc-client} has no
 * request for it. The token requests go through that client. The polling policy — when to stop, how
 * long to wait, and what to tell the user meanwhile — stays here, because that is the part RFC 8628
 * leaves to the client.
 */
public final class DeviceFlow {

    public static final String GRANT_TYPE = "urn:ietf:params:oauth:grant-type:device_code";

    /** RFC 8628 §3.5: the user has not finished yet, poll again. */
    private static final String AUTHORIZATION_PENDING = "authorization_pending";
    /** RFC 8628 §3.5: poll again, but less often. */
    private static final String SLOW_DOWN = "slow_down";
    /** RFC 8628 §3.5: the device code is over. */
    private static final String EXPIRED_TOKEN = "expired_token";
    /** RFC 6749 §4.1.2.1, reused by RFC 8628 §3.5: the user refused. */
    private static final String ACCESS_DENIED = "access_denied";

    /** RFC 8628 §3.5: {@code slow_down} means add five seconds, and the increase is cumulative. */
    private static final int SLOW_DOWN_INCREMENT = 5;

    /** How often to reassure the user that a silent poll loop is still alive. */
    private static final Duration PROGRESS_EVERY = Duration.ofSeconds(30);

    private DeviceFlow() {
    }

    public static DeviceAuthorization authorize(OidcEndpoints endpoints, String clientId, String scope, Pkce pkce) {
        String url = endpoints.deviceAuthorizationEndpoint();

        // PKCE is not part of RFC 8628; Keycloak nonetheless binds the challenge sent here to the
        // verifier sent at token exchange.
        Map<String, String> form = new LinkedHashMap<>();
        form.put("client_id", clientId);
        form.put("scope", scope);
        form.put("code_challenge", pkce.challenge());
        form.put("code_challenge_method", "S256");

        JsonNode body = OidcHttp.json(OidcHttp.postForm(url, form), url);

        // Decided on the body rather than the status: an authorization server is free to report a
        // refusal with 200, and the error field is what actually decides.
        String error = OidcHttp.text(body, "error");
        if (error != null) {
            throw new AuthException("Device authorization refused: " + error
                    + OidcHttp.describe(OidcHttp.text(body, "error_description")));
        }
        return DeviceAuthorization.from(body, url);
    }

    /**
     * Polls the token endpoint until the human approves, denies, or the device code expires.
     * <p>
     * Every non-success is an HTTP 400 carrying a JSON {@code error} field — {@code
     * authorization_pending} and {@code access_denied} are indistinguishable by status code. This
     * branches on {@code error} alone; branching on the status would turn a denial into a poll loop
     * that runs until timeout.
     */
    public static TokenSet poll(OidcEndpoints endpoints,
                                String clientId,
                                DeviceAuthorization authorization,
                                Pkce pkce,
                                Consumer<String> progress) {

        // Bound the loop on wall-clock time, not iteration count: the interval grows on slow_down,
        // so a fixed number of attempts would not correspond to expires_in.
        Instant deadline = Instant.now().plusSeconds(authorization.expiresInSeconds());
        int intervalSeconds = authorization.intervalSeconds();
        Instant lastProgress = Instant.now();

        while (true) {
            if (Instant.now().isAfter(deadline)) {
                throw new AuthException("The login code expired before it was approved. Run 'debezium auth login' again.");
            }

            sleep(intervalSeconds);

            String code;
            String description;
            try {
                // Stop immediately on success — a device_code is single-use and a further poll would
                // come back as invalid_grant, which reads like a failure after an actual success.
                return OidcTokens.deviceCode(endpoints, clientId, authorization.deviceCode(), pkce.verifier());
            }
            catch (OidcTokens.ErrorResponse error) {
                code = error.code();
                description = error.description();
            }

            if (AUTHORIZATION_PENDING.equals(code)) {
                if (Duration.between(lastProgress, Instant.now()).compareTo(PROGRESS_EVERY) >= 0) {
                    long remaining = Duration.between(Instant.now(), deadline).toSeconds();
                    progress.accept("Still waiting for approval… (" + remaining + "s left)");
                    lastProgress = Instant.now();
                }
            }
            else if (SLOW_DOWN.equals(code)) {
                intervalSeconds += SLOW_DOWN_INCREMENT;
                progress.accept("Server asked us to slow down; polling every " + intervalSeconds + "s.");
            }
            else if (ACCESS_DENIED.equals(code)) {
                throw new AuthException("Login was denied in the browser.");
            }
            else if (EXPIRED_TOKEN.equals(code)) {
                throw new AuthException("The login code expired before it was approved. Run 'debezium auth login' again.");
            }
            else {
                throw new AuthException("Login failed: " + code + OidcHttp.describe(description));
            }
        }
    }

    private static void sleep(int seconds) {
        try {
            Thread.sleep(seconds * 1000L);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AuthException("Login was interrupted.");
        }
    }
}
