/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.jbang.core.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * A PKCE verifier/challenge pair, bound to a single login attempt.
 * <p>
 * The verifier, its challenge and the {@code device_code} form one triple with the lifetime of one
 * login: the challenge goes up with the device authorization request and the verifier comes back on
 * every token poll. Regenerating any part of it mid-flow fails as {@code Code not valid}.
 * <p>
 * RFC 7636: the verifier is 32 random bytes in unpadded BASE64URL, which gives 43 characters of the
 * unreserved alphabet (§4.1); the challenge is the unpadded BASE64URL(SHA256(ASCII(verifier)))
 * (§4.2).
 */
public final class Pkce {

    private static final Base64.Encoder BASE64_URL = Base64.getUrlEncoder().withoutPadding();
    private static final int VERIFIER_BYTES = 32;

    private final String verifier;
    private final String challenge;

    private Pkce(String verifier) {
        this.verifier = verifier;
        this.challenge = challengeFor(verifier);
    }

    public static Pkce generate() {
        byte[] random = new byte[VERIFIER_BYTES];
        // Created per login, not kept in a static field: a generator created while the native image
        // is built would carry its seed into every copy of the binary.
        new SecureRandom().nextBytes(random);
        return new Pkce(BASE64_URL.encodeToString(random));
    }

    static String challengeFor(String verifier) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return BASE64_URL.encodeToString(digest);
        }
        catch (NoSuchAlgorithmException e) {
            // Every Java platform is required to provide SHA-256.
            throw new IllegalStateException(e);
        }
    }

    public String verifier() {
        return verifier;
    }

    public String challenge() {
        return challenge;
    }
}
