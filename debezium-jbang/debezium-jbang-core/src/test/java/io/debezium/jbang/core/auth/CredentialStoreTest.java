/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.jbang.core.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.debezium.jbang.configuration.Authentication;
import io.debezium.jbang.configuration.Configuration;

public class CredentialStoreTest {

    @TempDir
    Path home;

    private String originalHome;

    @BeforeEach
    public void redirectHome() throws Exception {
        originalHome = System.getProperty("user.home");
        System.setProperty("user.home", home.toString());
        Files.createDirectories(home.resolve(".dbz"));
        configureCredentials("~/.dbz/credentials.json");
    }

    @AfterEach
    public void restoreHome() {
        if (originalHome != null) {
            System.setProperty("user.home", originalHome);
        }
    }

    private static StoredCredential credential(String refreshToken) {
        return new StoredCredential("https://auth.example.com/realms/dmp", "dbz-cli", refreshToken,
                "someone@example.com", "Offline", "2026-08-03T10:00:00Z");
    }

    @Test
    public void shouldRoundTripACredential() {
        CredentialStore.save("https://api.example.com", credential("refresh-1"));

        StoredCredential loaded = CredentialStore.find("https://api.example.com");

        assertThat(loaded).isNotNull();
        assertThat(loaded.refreshToken()).isEqualTo("refresh-1");
        assertThat(loaded.issuer()).isEqualTo("https://auth.example.com/realms/dmp");
        assertThat(loaded.subject()).isEqualTo("someone@example.com");
        assertThat(loaded.refreshTokenType()).isEqualTo("Offline");
    }

    /**
     * The file holds a long-lived credential, so the mode is the security boundary — the default
     * umask is not enough on a shared machine.
     */
    @Test
    public void shouldCreateTheFileMode0600() throws Exception {
        CredentialStore.save("https://api.example.com", credential("refresh-1"));

        Path file = CredentialStore.path();

        assertThat(Files.exists(file)).isTrue();
        assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(file))).isEqualTo("rw-------");
    }

    @Test
    public void shouldUseTheConfiguredCredentialsFile() {
        configureCredentials(home.resolve("custom-credentials.json").toString());

        CredentialStore.save("https://api.example.com", credential("refresh-1"));

        assertThat(CredentialStore.path()).isEqualTo(home.resolve("custom-credentials.json"));
        assertThat(Files.exists(home.resolve("custom-credentials.json"))).isTrue();
        assertThat(Files.exists(home.resolve(".dbz/credentials.json"))).isFalse();
    }

    /** Otherwise one platform accumulates an entry per spelling of its address. */
    @Test
    public void shouldTreatTrailingSlashesAsTheSamePlatform() {
        CredentialStore.save("https://api.example.com/", credential("refresh-1"));

        assertThat(CredentialStore.find("https://api.example.com")).isNotNull();
        assertThat(CredentialStore.loadAll()).hasSize(1);
    }

    /** One CLI holds a local and a remote session at once; the address selects the token. */
    @Test
    public void shouldKeepCredentialsForSeveralPlatformsSideBySide() {
        CredentialStore.save("https://api.example.com", credential("remote-token"));
        CredentialStore.save("http://localhost:8080", credential("local-token"));

        assertThat(CredentialStore.find("https://api.example.com").refreshToken()).isEqualTo("remote-token");
        assertThat(CredentialStore.find("http://localhost:8080").refreshToken()).isEqualTo("local-token");
        assertThat(CredentialStore.loadAll()).hasSize(2);
    }

    @Test
    public void shouldOverwriteTheCredentialForAKnownPlatform() {
        CredentialStore.save("https://api.example.com", credential("old"));
        CredentialStore.save("https://api.example.com", credential("new"));

        assertThat(CredentialStore.find("https://api.example.com").refreshToken()).isEqualTo("new");
        assertThat(CredentialStore.loadAll()).hasSize(1);
    }

    @Test
    public void shouldRemoveOnlyTheRequestedPlatform() {
        CredentialStore.save("https://api.example.com", credential("remote-token"));
        CredentialStore.save("http://localhost:8080", credential("local-token"));

        assertThat(CredentialStore.remove("https://api.example.com")).isTrue();

        assertThat(CredentialStore.find("https://api.example.com")).isNull();
        assertThat(CredentialStore.find("http://localhost:8080")).isNotNull();
    }

    @Test
    public void shouldReportNothingRemovedForAnUnknownPlatform() {
        assertThat(CredentialStore.remove("https://api.unknown.example")).isFalse();
    }

    @Test
    public void shouldReturnNoCredentialsWhenTheFileDoesNotExist() {
        assertThat(CredentialStore.loadAll()).isEmpty();
        assertThat(CredentialStore.find("https://api.example.com")).isNull();
    }

    /** A write interrupted right after creating the file leaves it empty; that must not lock the user out. */
    @Test
    public void shouldReturnNoCredentialsWhenTheFileIsEmpty() throws Exception {
        writeCredentialsFile("");

        assertThat(CredentialStore.loadAll()).isEmpty();

        CredentialStore.save("https://api.example.com", credential("refresh-1"));
        assertThat(CredentialStore.find("https://api.example.com").refreshToken()).isEqualTo("refresh-1");
    }

    @Test
    public void shouldReturnNoCredentialsWhenTheFileHasNoCredentialsField() throws Exception {
        writeCredentialsFile("{}");

        assertThat(CredentialStore.loadAll()).isEmpty();

        CredentialStore.save("https://api.example.com", credential("refresh-1"));
        assertThat(CredentialStore.loadAll()).hasSize(1);
    }

    /** A file written by a newer CLI must still load in this one. */
    @Test
    public void shouldIgnoreUnknownFieldsAtTheRoot() throws Exception {
        writeCredentialsFile("""
                {
                  "version": 2,
                  "credentials": {
                    "https://api.example.com": { "issuer": "https://auth.example.com/realms/dmp", "refreshToken": "refresh-1" }
                  }
                }
                """);

        assertThat(CredentialStore.find("https://api.example.com").refreshToken()).isEqualTo("refresh-1");
    }

    @Test
    public void shouldIgnoreUnknownFieldsInACredential() throws Exception {
        writeCredentialsFile("""
                {
                  "credentials": {
                    "https://api.example.com": { "refreshToken": "refresh-1", "audience": "conductor" }
                  }
                }
                """);

        StoredCredential loaded = CredentialStore.find("https://api.example.com");

        assertThat(loaded.refreshToken()).isEqualTo("refresh-1");
        assertThat(loaded.issuer()).isNull();
    }

    /** Following the link would put the tokens in a file chosen by whoever made the link. */
    @Test
    public void shouldReplaceASymbolicLinkInsteadOfWritingThroughIt() throws Exception {
        Path elsewhere = home.resolve("elsewhere.json");
        Files.writeString(elsewhere, "{\"credentials\":{}}");
        Files.createSymbolicLink(CredentialStore.path(), elsewhere);

        CredentialStore.save("https://api.example.com", credential("refresh-1"));

        assertThat(Files.isSymbolicLink(CredentialStore.path())).isFalse();
        assertThat(Files.readString(elsewhere)).isEqualTo("{\"credentials\":{}}");
        assertThat(CredentialStore.find("https://api.example.com").refreshToken()).isEqualTo("refresh-1");
    }

    @Test
    public void shouldMakeAFilePrivateThatOthersCouldRead() throws Exception {
        writeCredentialsFile("{\"credentials\":{}}");
        Files.setPosixFilePermissions(CredentialStore.path(), PosixFilePermissions.fromString("rw-r--r--"));

        CredentialStore.save("https://api.example.com", credential("refresh-1"));

        assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(CredentialStore.path()))).isEqualTo("rw-------");
    }

    @Test
    public void shouldLeaveOnlyTheCredentialsFileBehind() throws Exception {
        CredentialStore.save("https://api.example.com", credential("refresh-1"));
        CredentialStore.save("https://other.example.com", credential("refresh-2"));
        CredentialStore.remove("https://other.example.com");

        try (Stream<Path> files = Files.list(CredentialStore.path().getParent())) {
            assertThat(files.map(file -> file.getFileName().toString())).containsExactly("credentials.json");
        }
    }

    /** A write that cannot be done must not cost the sessions that were stored before. */
    @Test
    public void shouldKeepTheStoredSessionsWhenAWriteFails() throws Exception {
        CredentialStore.save("https://api.example.com", credential("refresh-1"));
        Path directory = CredentialStore.path().getParent();
        Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("r-x------"));
        try {
            assertThatThrownBy(() -> CredentialStore.save("https://other.example.com", credential("refresh-2")))
                    .isInstanceOf(AuthException.class)
                    .hasMessageContaining("Cannot write");
        }
        finally {
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwx------"));
        }

        assertThat(CredentialStore.loadAll()).containsOnlyKeys("https://api.example.com");
        assertThat(CredentialStore.find("https://api.example.com").refreshToken()).isEqualTo("refresh-1");
    }

    private static void configureCredentials(String path) {
        Authentication authentication = new Authentication();
        authentication.setCredentials(path);
        Configuration configuration = new Configuration();
        configuration.setAuthentication(authentication);
        CredentialStore.configure(configuration);
    }

    private static void writeCredentialsFile(String content) throws Exception {
        Path file = CredentialStore.path();
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }
}
