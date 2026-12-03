/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.jbang.core.auth;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.stream.Collectors;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Shared plumbing for the calls to the authorization server that {@code quarkus-oidc-client} does
 * not cover: the discovery document, the device authorization request and the logout.
 * <p>
 * Deliberately not the Quarkus REST client: these calls go to the authorization server, not to the
 * platform API, so they must not pick up the bearer filter or the platform base URI.
 */
final class OidcHttp {

    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    static final Duration READ_TIMEOUT = Duration.ofSeconds(30);

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private OidcHttp() {
    }

    /** Status and body of a response, whatever the status was. */
    record Response(int status, String body) {

        boolean isSuccess() {
            return status >= 200 && status < 300;
        }
    }

    static Response get(String url) {
        return send(HttpRequest.newBuilder(uri(url)).GET(), url);
    }

    static Response postForm(String url, Map<String, String> form) {
        String body = form.entrySet().stream()
                .map(entry -> encode(entry.getKey()) + "=" + encode(entry.getValue()))
                .collect(Collectors.joining("&"));
        return send(HttpRequest.newBuilder(uri(url))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)), url);
    }

    /** Applies the CLI's timeouts and turns a transport failure into a message naming the endpoint. */
    private static Response send(HttpRequest.Builder request, String url) {
        request.timeout(READ_TIMEOUT).header("Accept", "application/json");
        // Built per call, not kept in a static field: a client created while the native image is
        // built would be frozen into it. The CLI makes a handful of these calls per run.
        HttpClient client = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
        try {
            HttpResponse<String> response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
            return new Response(response.statusCode(), response.body());
        }
        catch (IOException e) {
            throw new AuthException("Cannot reach " + url + " — " + reason(e), e);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AuthException("Interrupted while calling " + url, e);
        }
    }

    /**
     * Reads the JSON body whatever the status was.
     * <p>
     * The OAuth error taxonomy lives in the JSON {@code error} field, not in the status code, so the
     * caller has to see the body of a failed response, not an exception.
     */
    static JsonNode json(Response response, String url) {
        JsonNode body = parse(response.body());
        if (body == null) {
            throw new AuthException("Non-JSON response (HTTP " + response.status() + ") from " + url
                    + " — is this an OIDC issuer URL? First bytes: " + head(response.body()));
        }
        return body;
    }

    /** @return the payload as a JSON object, or {@code null} when it is anything else */
    static JsonNode parse(String payload) {
        if (payload == null || payload.isBlank()) {
            return null;
        }
        try {
            JsonNode node = MAPPER.readTree(payload);
            return node != null && node.isObject() ? node : null;
        }
        catch (JacksonException e) {
            return null;
        }
    }

    /** @return the value of a string member, or {@code null} when it is absent or not a string */
    static String text(JsonNode object, String name) {
        JsonNode value = object.get(name);
        return value != null && value.isString() ? value.stringValue() : null;
    }

    /** Renders {@code error_description} as a trailing parenthetical, or nothing when absent. */
    static String describe(String errorDescription) {
        return errorDescription == null ? "" : " (" + errorDescription + ")";
    }

    static String head(String payload) {
        if (payload == null || payload.isBlank()) {
            return "(empty body)";
        }
        // An HTML error page comes with line breaks and indentation; keep the message on one line.
        String trimmed = payload.strip().replaceAll("\\s+", " ");
        return trimmed.length() <= 120 ? trimmed : trimmed.substring(0, 120) + "…";
    }

    private static URI uri(String url) {
        try {
            return URI.create(url);
        }
        catch (IllegalArgumentException e) {
            throw new AuthException("Not a valid URL: " + url, e);
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    /** A connection refused has no message at all in {@code java.net.http}; the class name says it. */
    private static String reason(IOException e) {
        return e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
    }
}
