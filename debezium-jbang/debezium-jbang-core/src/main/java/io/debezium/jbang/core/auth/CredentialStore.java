/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.jbang.core.auth;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import io.debezium.jbang.configuration.Configuration;
import io.quarkus.runtime.annotations.RegisterForReflection;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Refresh tokens on disk, at the configured credentials path, mode 0600.
 * <p>
 * Deliberately not {@code config.yaml}: that file holds platform addresses, looks shareable, and
 * eventually someone commits it. Credentials live in a separate file that never looks safe to copy.
 * <p>
 * Entries are keyed by <em>platform address</em>, matching the {@code --platform-address} resolution
 * chain, so one CLI can hold a local and a remote session at once and choosing the address chooses
 * the token.
 */
public final class CredentialStore {

    private static final Set<PosixFilePermission> FILE_MODE = PosixFilePermissions.fromString("rw-------");

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static Path credentialsFile;

    private CredentialStore() {
    }

    public static void configure(Configuration configuration) {
        credentialsFile = configuration.getResolvedCredentials();
    }

    public static Path path() {
        return credentialsFile;
    }

    /** Trailing slashes would otherwise produce two entries for one platform. */
    public static String normalizeKey(String platformAddress) {
        if (platformAddress == null) {
            return null;
        }
        String trimmed = platformAddress.strip();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    public static StoredCredential find(String platformAddress) {
        return loadAll().get(normalizeKey(platformAddress));
    }

    public static Map<String, StoredCredential> loadAll() {
        Path file = path();
        try {
            // An empty file holds no session.
            if (!Files.exists(file) || Files.size(file) == 0) {
                return new LinkedHashMap<>();
            }
            return MAPPER.readValue(file.toFile(), CredentialsFile.class).credentials();
        }
        catch (IOException | JacksonException e) {
            throw new AuthException("Cannot read " + file + ": " + e.getMessage(), e);
        }
    }

    public static void save(String platformAddress, StoredCredential credential) {
        Map<String, StoredCredential> all = loadAll();
        all.put(normalizeKey(platformAddress), credential);
        writeAll(all);
    }

    /** @return true if there was something to remove. */
    public static boolean remove(String platformAddress) {
        Map<String, StoredCredential> all = loadAll();
        if (all.remove(normalizeKey(platformAddress)) == null) {
            return false;
        }
        writeAll(all);
        return true;
    }

    /**
     * Writes a new file beside the destination and moves it over the destination in one step.
     * <p>
     * The new file is private from the moment it is created, so the tokens are never in a file that
     * others can read. A write that fails or is interrupted leaves the sessions that were there. And
     * a symbolic link at the destination is replaced by the file, not followed to another place.
     */
    private static void writeAll(Map<String, StoredCredential> credentials) {
        Path file = path();
        Path written = null;
        try {
            written = createPrivateFile(file);
            MAPPER.writerWithDefaultPrettyPrinter().writeValue(written.toFile(), new CredentialsFile(credentials));
            Files.move(written, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        }
        catch (IOException | JacksonException e) {
            deleteQuietly(written);
            throw new AuthException("Cannot write " + file + ": " + e.getMessage(), e);
        }
    }

    private static Path createPrivateFile(Path destination) throws IOException {
        Path directory = destination.toAbsolutePath().getParent();
        String prefix = "." + destination.getFileName() + ".";
        if (!directory.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            // Windows: there is no file mode; the folder of the user profile is what keeps it private.
            return Files.createTempFile(directory, prefix, ".tmp");
        }
        Path created = Files.createTempFile(directory, prefix, ".tmp", PosixFilePermissions.asFileAttribute(FILE_MODE));
        // Some mounts (FAT, some network shares) accept the mode and do not keep it.
        Set<PosixFilePermission> kept = Files.getPosixFilePermissions(created);
        if (!FILE_MODE.containsAll(kept)) {
            Files.delete(created);
            throw new IOException("a file in " + directory + " cannot be made private (mode "
                    + PosixFilePermissions.toString(kept) + "); choose another place with authentication.credentials");
        }
        return created;
    }

    private static void deleteQuietly(Path file) {
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(file);
        }
        catch (IOException e) {
            // The write already failed and that is what is reported.
        }
    }

    /** The file as a whole: credentials keyed by platform address. */
    @RegisterForReflection
    @JsonIgnoreProperties(ignoreUnknown = true)
    record CredentialsFile(@JsonProperty("credentials") Map<String, StoredCredential> credentials) {

        CredentialsFile {
            if (credentials == null) {
                credentials = new LinkedHashMap<>();
            }
        }
    }
}
