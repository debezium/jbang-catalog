/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.jbang.core.auth;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import io.quarkus.arc.Arc;
import io.quarkus.oidc.client.OidcClient;
import io.quarkus.oidc.client.OidcClientException;
import io.quarkus.oidc.client.OidcClients;
import io.quarkus.oidc.client.Tokens;
import io.quarkus.oidc.client.runtime.OidcClientConfig;
import io.smallrye.mutiny.Uni;

import tools.jackson.databind.JsonNode;

/**
 * The two token endpoint requests of this CLI, made with {@code quarkus-oidc-client}.
 * <p>
 * The issuer and the client id are only known when a command runs — they come from the command
 * line, the configuration file or a stored session — so the client cannot be declared in
 * {@code application.properties}. It is created here, once per token endpoint and client id.
 */
final class OidcTokens {

    private static final Map<String, OidcClient> CLIENTS = new ConcurrentHashMap<>();

    private OidcTokens() {
    }

    /**
     * An error response of the token endpoint (RFC 6749 §5.2).
     * <p>
     * Which errors end a login and which only mean "not yet" is the caller's business, so the code
     * is handed over as it came.
     */
    static final class ErrorResponse extends RuntimeException {

        private final String code;
        private final String description;

        ErrorResponse(String code, String description) {
            super(code + OidcHttp.describe(description));
            this.code = code;
            this.description = description;
        }

        String code() {
            return code;
        }

        String description() {
            return description;
        }
    }

    /** One poll of the device grant (RFC 8628 §3.4). */
    static TokenSet deviceCode(OidcEndpoints endpoints, String clientId, String deviceCode, String codeVerifier) {
        return request(endpoints, clientId, client -> client.getTokens(Map.of(
                "device_code", deviceCode,
                "code_verifier", codeVerifier)));
    }

    static TokenSet refresh(OidcEndpoints endpoints, String clientId, String refreshToken) {
        return request(endpoints, clientId, client -> client.refreshTokens(refreshToken));
    }

    private static TokenSet request(OidcEndpoints endpoints, String clientId, Function<OidcClient, Uni<Tokens>> grant) {
        String url = endpoints.tokenEndpoint();
        OidcClient client;
        try {
            client = client(endpoints, clientId);
        }
        catch (RuntimeException e) {
            // Kept apart from the request below: nothing was sent yet, so there is no response to read.
            throw new AuthException("Could not prepare the request to " + url + " — " + reason(e), e);
        }
        try {
            // The commands run on the main thread, never on an event loop, so waiting here is fine.
            return TokenSet.from(grant.apply(client).await().atMost(OidcHttp.READ_TIMEOUT));
        }
        catch (OidcClientException e) {
            // The client reports any answer other than 200 this way, with the response body as the
            // message. For an OAuth error that body is a JSON object with an "error" member.
            JsonNode body = OidcHttp.parse(e.getMessage());
            String code = body == null ? null : OidcHttp.text(body, "error");
            if (code == null) {
                throw new AuthException("Could not read the token response from " + url
                        + " — is this an OIDC issuer URL? First bytes: " + OidcHttp.head(e.getMessage()), e);
            }
            throw new ErrorResponse(code, OidcHttp.text(body, "error_description"));
        }
        catch (AuthException e) {
            throw e;
        }
        catch (RuntimeException e) {
            // No answer at all (refused, timed out), or an answer the client could not read.
            throw new AuthException("The request to " + url + " failed — " + reason(e), e);
        }
    }

    private static OidcClient client(OidcEndpoints endpoints, String clientId) {
        return CLIENTS.computeIfAbsent(endpoints.tokenEndpoint() + '\n' + clientId, key -> {
            OidcClientConfig config = OidcClientConfig.builder()
                    .id(clientId)
                    .authServerUrl(endpoints.issuer())
                    // The discovery document was already read by OidcDiscovery; reading it a second
                    // time here would cost one more request for the same answer.
                    .discoveryEnabled(false)
                    .tokenPath(endpoints.tokenEndpoint())
                    // A public client: no secret is configured, so the client id goes in the form.
                    .clientId(clientId)
                    .grant(OidcClientConfig.Grant.Type.DEVICE)
                    .connectionTimeout(OidcHttp.CONNECT_TIMEOUT)
                    .build();
            return Arc.container().instance(OidcClients.class).get()
                    .newClient(config)
                    .await().atMost(OidcHttp.READ_TIMEOUT);
        });
    }

    private static String reason(RuntimeException e) {
        Throwable cause = e.getCause() != null ? e.getCause() : e;
        return cause.getMessage() != null ? cause.getMessage() : cause.getClass().getSimpleName();
    }
}
