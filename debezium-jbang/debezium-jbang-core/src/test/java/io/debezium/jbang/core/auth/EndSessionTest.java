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
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

/**
 * The logout request is posted by hand, so its form and the reading of its answer are pinned here.
 */
public class EndSessionTest {

    private HttpServer server;
    private OidcEndpoints endpoints;

    private volatile int status = 204;
    private volatile String answer = "";
    private final Map<String, String> received = new HashMap<>();

    @BeforeEach
    public void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/logout", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            synchronized (received) {
                for (String pair : body.split("&")) {
                    int split = pair.indexOf('=');
                    if (split > 0) {
                        received.put(URLDecoder.decode(pair.substring(0, split), StandardCharsets.UTF_8),
                                URLDecoder.decode(pair.substring(split + 1), StandardCharsets.UTF_8));
                    }
                }
            }
            byte[] payload = answer.getBytes(StandardCharsets.UTF_8);
            // 204 carries no body at all: -1 tells the test server not to send one.
            exchange.sendResponseHeaders(status, payload.length == 0 ? -1 : payload.length);
            if (payload.length > 0) {
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(payload);
                }
            }
            exchange.close();
        });
        server.start();
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        endpoints = new OidcEndpoints(base, base + "/device", base + "/token", base + "/logout");
    }

    @AfterEach
    public void stopServer() {
        server.stop(0);
    }

    /** The refresh token contains characters that must survive the form encoding untouched. */
    @Test
    public void shouldSendTheClientAndTheRefreshToken() {
        TokenEndpoint.endSession(endpoints, "dbz-cli", "refresh+abc/def=");

        assertThat(received)
                .containsEntry("client_id", "dbz-cli")
                .containsEntry("refresh_token", "refresh+abc/def=");
    }

    @Test
    public void shouldReportTheServerError() {
        status = 400;
        answer = "{\"error\":\"invalid_grant\",\"error_description\":\"Invalid refresh token\"}";

        assertThatThrownBy(() -> TokenEndpoint.endSession(endpoints, "dbz-cli", "refresh-abc"))
                .isInstanceOf(AuthException.class)
                .hasMessageContaining("invalid_grant")
                .hasMessageContaining("Invalid refresh token");
    }

    @Test
    public void shouldSayWhenTheIssuerHasNoLogout() {
        OidcEndpoints withoutLogout = new OidcEndpoints(endpoints.issuer(), endpoints.deviceAuthorizationEndpoint(),
                endpoints.tokenEndpoint(), null);

        assertThatThrownBy(() -> TokenEndpoint.endSession(withoutLogout, "dbz-cli", "refresh-abc"))
                .isInstanceOf(AuthException.class)
                .hasMessageContaining("end_session_endpoint");
    }

    /** Only a credentials file changed by hand can hold a session without a refresh token. */
    @Test
    public void shouldNotCallTheIssuerWithoutARefreshToken() {
        assertThatThrownBy(() -> TokenEndpoint.endSession(endpoints, "dbz-cli", null))
                .isInstanceOf(AuthException.class)
                .hasMessageContaining("no refresh token");

        assertThat(received).isEmpty();
    }
}
