/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.jbang.core.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

/**
 * The discovery document is read by the CLI itself, so what it accepts and refuses is pinned here.
 */
public class OidcDiscoveryTest {

    private HttpServer server;
    private String issuer;

    private volatile int status = 200;
    private volatile String document;

    @BeforeEach
    public void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        issuer = "http://127.0.0.1:" + server.getAddress().getPort() + "/realms/dmp";
        server.createContext("/realms/dmp/.well-known/openid-configuration", exchange -> {
            byte[] payload = document.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, payload.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(payload);
            }
        });
        server.start();
        document = document(issuer, true, true);
    }

    @AfterEach
    public void stopServer() {
        server.stop(0);
    }

    private static String document(String issuer, boolean deviceEndpoint, boolean endSessionEndpoint) {
        return "{\"issuer\":\"" + issuer + "\","
                + "\"token_endpoint\":\"" + issuer + "/token\","
                + (deviceEndpoint ? "\"device_authorization_endpoint\":\"" + issuer + "/device\"," : "")
                + (endSessionEndpoint ? "\"end_session_endpoint\":\"" + issuer + "/logout\"," : "")
                + "\"jwks_uri\":\"" + issuer + "/certs\"}";
    }

    @Test
    public void shouldReadTheEndpointsTheCliUses() {
        OidcEndpoints endpoints = OidcDiscovery.discover(issuer);

        assertThat(endpoints.issuer()).isEqualTo(issuer);
        assertThat(endpoints.tokenEndpoint()).isEqualTo(issuer + "/token");
        assertThat(endpoints.deviceAuthorizationEndpoint()).isEqualTo(issuer + "/device");
        assertThat(endpoints.endSessionEndpoint()).isEqualTo(issuer + "/logout");
    }

    @Test
    public void shouldAcceptAnIssuerWrittenWithATrailingSlash() {
        assertThat(OidcDiscovery.discover(issuer + "/").issuer()).isEqualTo(issuer);
    }

    /** Logout is optional: an issuer without it must still allow login. */
    @Test
    public void shouldAllowAnIssuerWithoutEndSessionEndpoint() {
        document = document(issuer, true, false);

        assertThat(OidcDiscovery.discover(issuer).endSessionEndpoint()).isNull();
    }

    @Test
    public void shouldSayThatTheDeviceGrantIsNotEnabled() {
        document = document(issuer, false, true);

        assertThatThrownBy(() -> OidcDiscovery.discover(issuer))
                .isInstanceOf(AuthException.class)
                .hasMessageContaining("device_authorization_endpoint");
    }

    /** A document that names another issuer could name any endpoints: it must not be trusted. */
    @Test
    public void shouldRefuseADocumentThatNamesAnotherIssuer() {
        document = document("https://evil.example.com/realms/dmp", true, true);

        assertThatThrownBy(() -> OidcDiscovery.discover(issuer))
                .isInstanceOf(AuthException.class)
                .hasMessageContaining("another issuer");
    }

    @Test
    public void shouldSayWhenTheAddressIsNotAnIssuer() {
        status = 404;
        document = "<html>Not Found</html>";

        assertThatThrownBy(() -> OidcDiscovery.discover(issuer))
                .isInstanceOf(AuthException.class)
                .hasMessageContaining("is this an OIDC issuer URL?")
                .hasMessageContaining("404");
    }

    @Test
    public void shouldSayWhenTheIssuerCannotBeReached() {
        server.stop(0);

        assertThatThrownBy(() -> OidcDiscovery.discover(issuer))
                .isInstanceOf(AuthException.class)
                .hasMessageContaining("Cannot reach");
    }

    @Test
    public void shouldAskForAnIssuerWhenNoneIsGiven() {
        assertThatThrownBy(() -> OidcDiscovery.discover(" "))
                .isInstanceOf(AuthException.class)
                .hasMessageContaining("--issuer");
    }
}
