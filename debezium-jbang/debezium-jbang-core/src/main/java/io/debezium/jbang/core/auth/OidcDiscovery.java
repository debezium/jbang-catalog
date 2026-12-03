/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.jbang.core.auth;

import tools.jackson.databind.JsonNode;

/**
 * Reads the OpenID Provider metadata for an issuer.
 * <p>
 * {@code quarkus-oidc-client} reads the discovery document too, but only for the token and
 * revocation endpoints. This CLI also needs {@code device_authorization_endpoint} and
 * {@code end_session_endpoint}, so it reads the document itself, once, and hands the token endpoint
 * to the client.
 */
public final class OidcDiscovery {

    private static final String WELL_KNOWN_PATH = "/.well-known/openid-configuration";

    private OidcDiscovery() {
    }

    public static OidcEndpoints discover(String issuer) {
        if (issuer == null || issuer.isBlank()) {
            throw new AuthException("No OIDC issuer configured. Pass --issuer, set DEBEZIUM_OIDC_ISSUER, "
                    + "or add 'issuer' to the environment in ~/.dbz/config.yaml");
        }
        String base = issuer.endsWith("/") ? issuer.substring(0, issuer.length() - 1) : issuer;
        String url = base + WELL_KNOWN_PATH;

        OidcHttp.Response response;
        try {
            response = OidcHttp.get(url);
        }
        catch (AuthException e) {
            throw new AuthException("Cannot read the OpenID configuration for " + base
                    + " — is this an OIDC issuer URL? " + e.getMessage(), e);
        }
        JsonNode metadata = OidcHttp.parse(response.body());
        if (!response.isSuccess() || metadata == null) {
            throw new AuthException("Cannot read the OpenID configuration for " + base
                    + " — is this an OIDC issuer URL? HTTP " + response.status() + " from " + url
                    + ", first bytes: " + OidcHttp.head(response.body()));
        }

        // OpenID Connect Discovery §4.3: the issuer in the document must be the one that was asked
        // for. Without the check, a document served from the wrong place could name any endpoints.
        String advertisedIssuer = OidcHttp.text(metadata, "issuer");
        if (!base.equals(advertisedIssuer)) {
            throw new AuthException("Cannot read the OpenID configuration for " + base
                    + " — the document names another issuer: " + advertisedIssuer);
        }

        String tokenEndpoint = OidcHttp.text(metadata, "token_endpoint");
        if (tokenEndpoint == null) {
            throw new AuthException("Discovery document for " + base + " has no token_endpoint");
        }
        String deviceEndpoint = OidcHttp.text(metadata, "device_authorization_endpoint");
        if (deviceEndpoint == null) {
            throw new AuthException("Issuer " + base + " does not advertise device_authorization_endpoint — "
                    + "the device grant is not enabled on this realm");
        }

        return new OidcEndpoints(
                advertisedIssuer,
                deviceEndpoint,
                tokenEndpoint,
                OidcHttp.text(metadata, "end_session_endpoint"));
    }
}
