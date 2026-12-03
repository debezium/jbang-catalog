/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.jbang.core.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.Test;

/**
 * What a login stores, for the token responses an issuer may give: OAuth requires neither a JWT as
 * access token nor a refresh token.
 */
public class StoredCredentialTest {

    private static final String ISSUER = "https://auth.example.com/realms/dmp";
    private static final Instant IN_FIVE_MINUTES = Instant.now().plusSeconds(300);

    @Test
    public void shouldKeepTheIdentityAndTheTokenTypeOfJwtTokens() {
        TokenSet tokens = new TokenSet(JwtFixtures.ACCESS_TOKEN, JwtFixtures.refreshToken("Offline"), "openid", IN_FIVE_MINUTES);

        StoredCredential credential = StoredCredential.fromLogin(ISSUER, "dbz-cli", tokens);

        assertThat(credential.issuer()).isEqualTo(ISSUER);
        assertThat(credential.clientId()).isEqualTo("dbz-cli");
        assertThat(credential.refreshToken()).isEqualTo(tokens.refreshToken());
        assertThat(credential.subject()).isEqualTo("someone@example.com");
        assertThat(credential.refreshTokenType()).isEqualTo("Offline");
        assertThat(credential.obtainedAt()).isNotBlank();
    }

    @Test
    public void shouldAcceptOpaqueTokens() {
        TokenSet tokens = new TokenSet("2YotnFZFEjr1zCsicMWpAA", "tGzv3JOkF0XG5Qx2TlKWIA", "openid", IN_FIVE_MINUTES);

        StoredCredential credential = StoredCredential.fromLogin(ISSUER, "dbz-cli", tokens);

        assertThat(credential.refreshToken()).isEqualTo("tGzv3JOkF0XG5Qx2TlKWIA");
        assertThat(credential.subject()).isNull();
        assertThat(credential.refreshTokenType()).isNull();
    }

    /** Saving it would report a login that every later command then finds broken. */
    @Test
    public void shouldRefuseALoginWithoutARefreshToken() {
        TokenSet tokens = new TokenSet(JwtFixtures.ACCESS_TOKEN, null, "openid", IN_FIVE_MINUTES);

        assertThatThrownBy(() -> StoredCredential.fromLogin(ISSUER, "dbz-cli", tokens))
                .isInstanceOf(AuthException.class)
                .hasMessageContaining("no refresh token")
                .hasMessageContaining("dbz-cli");
    }
}
