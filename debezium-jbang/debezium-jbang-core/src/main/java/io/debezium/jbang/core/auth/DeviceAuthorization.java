/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.jbang.core.auth;

import tools.jackson.databind.JsonNode;

/**
 * The device authorization response (RFC 8628 §3.2).
 * <p>
 * The {@code deviceCode} is a server-minted secret known only to this process and is never
 * displayed; the short {@code userCode} is the only thing the human sees. They are unrelated
 * mechanisms — the device grant has no authorization code, which is why PKCE protects nothing here
 * on its own and is carried only because Keycloak binds it to the token exchange.
 * <p>
 * Kept as a record of plain strings, so that the commands and their tests do not have to know how
 * the wire format was parsed.
 */
public record DeviceAuthorization(String deviceCode,
        String userCode,
        String verificationUri,
        String verificationUriComplete,
        int intervalSeconds,
        int expiresInSeconds) {

    /** RFC 8628 §3.2: the polling interval to use when the server does not send one. */
    private static final int DEFAULT_INTERVAL_SECONDS = 5;

    static DeviceAuthorization from(JsonNode body, String url) {
        return new DeviceAuthorization(
                required(body, "device_code", url),
                required(body, "user_code", url),
                required(body, "verification_uri", url),
                OidcHttp.text(body, "verification_uri_complete"),
                seconds(body, "interval", DEFAULT_INTERVAL_SECONDS, 0, url),
                // A code that is already over cannot be approved: say so now, not after the first poll.
                seconds(body, "expires_in", null, 1, url));
    }

    private static String required(JsonNode body, String name, String url) {
        String value = OidcHttp.text(body, name);
        if (value == null || value.isBlank()) {
            throw missing(name, url);
        }
        return value;
    }

    private static int seconds(JsonNode body, String name, Integer defaultValue, int minimum, String url) {
        JsonNode value = body.get(name);
        if (value == null || value.isNull()) {
            if (defaultValue == null) {
                throw missing(name, url);
            }
            return defaultValue;
        }
        Integer seconds = null;
        if (value.isIntegralNumber() && value.canConvertToInt()) {
            seconds = value.intValue();
        }
        else if (value.isString()) {
            // RFC 8628 §3.2 says a number, but some servers send it in quotes.
            try {
                seconds = Integer.valueOf(value.stringValue().strip());
            }
            catch (NumberFormatException e) {
                // Reported below, with the name of the field.
            }
        }
        if (seconds == null || seconds < minimum) {
            throw new AuthException("Could not read the device authorization response from " + url
                    + " — " + name + " is not a usable number of seconds");
        }
        return seconds;
    }

    private static AuthException missing(String name, String url) {
        return new AuthException("Could not read the device authorization response from " + url
                + " — " + name + " is missing");
    }
}
