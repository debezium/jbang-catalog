/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.jbang.core.auth;

import java.util.LinkedHashMap;
import java.util.Map;

import tools.jackson.databind.JsonNode;

/**
 * Token endpoint operations that are not part of obtaining the first token.
 */
public final class TokenEndpoint {

    private static final String INVALID_GRANT = "invalid_grant";

    /** Not written by a login; only a file changed by hand can be in this state. */
    private static final String NO_REFRESH_TOKEN = "The stored session holds no refresh token";

    private TokenEndpoint() {
    }

    /**
     * Exchanges a refresh token for a fresh access token.
     * <p>
     * {@code invalid_grant} is the one error worth distinguishing: it means the stored credential is
     * dead — revoked, or an SSO-bound refresh token that outlived the realm's idle timeout — and no
     * amount of retrying will fix it. Every other failure is worth surfacing verbatim.
     */
    public static TokenSet refresh(OidcEndpoints endpoints, String clientId, String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new CredentialExpiredException(NO_REFRESH_TOKEN);
        }
        try {
            return OidcTokens.refresh(endpoints, clientId, refreshToken);
        }
        catch (OidcTokens.ErrorResponse error) {
            if (INVALID_GRANT.equals(error.code())) {
                throw new CredentialExpiredException("Stored session is no longer valid" + OidcHttp.describe(error.description()));
            }
            throw new AuthException("Could not refresh the session: " + error.getMessage());
        }
    }

    /**
     * Ends the session at the authorization server so the offline token stops being usable.
     * <p>
     * Deleting the local file alone leaves a live offline session at the provider — the token is
     * long-lived by design, so only the server can actually end it.
     * <p>
     * This is not an OIDC RP-initiated logout with an {@code id_token_hint}; it is the back-channel
     * form Keycloak accepts, which takes the refresh token directly. {@code quarkus-oidc-client} has
     * no request for it, so the form is posted by hand.
     */
    public static void endSession(OidcEndpoints endpoints, String clientId, String refreshToken) {
        if (endpoints.endSessionEndpoint() == null) {
            throw new AuthException("This issuer does not advertise end_session_endpoint");
        }
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new AuthException(NO_REFRESH_TOKEN);
        }
        String url = endpoints.endSessionEndpoint();

        Map<String, String> form = new LinkedHashMap<>();
        form.put("client_id", clientId);
        form.put("refresh_token", refreshToken);

        OidcHttp.Response response = OidcHttp.postForm(url, form);

        // A successful back-channel logout answers 204 with no body at all, so success has to be
        // read off the status. Only a failure carries a JSON error object worth reporting.
        if (response.isSuccess()) {
            return;
        }
        JsonNode error = OidcHttp.json(response, url);
        throw new AuthException("Server-side logout failed: " + OidcHttp.text(error, "error")
                + OidcHttp.describe(OidcHttp.text(error, "error_description")));
    }
}
