package net.donila.friend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * Text files with the expected form of packets and saves, in src/test/stored of the loader project (each game version
 * has its own). gradle/unit-tests.gradle passes the folder and, with -PwriteStoredFiles, the order to write them.
 */
public final class StoredFiles {
    private static final String FOLDER = "mcfriend.storedFiles";
    private static final String WRITE = "mcfriend.writeStoredFiles";

    private StoredFiles() {
    }

    private static Path folder() {
        String folder = System.getProperty(FOLDER);
        assertNotNull(folder, "system property " + FOLDER + " is not set: run the tests through Gradle");
        return Path.of(folder);
    }

    /** Fails when the text differs from the stored file or there is no such file; writes the file when told to. */
    public static void check(String name, String actual) throws IOException {
        Path file = folder().resolve(name);
        if (Boolean.getBoolean(WRITE)) {
            Files.createDirectories(file.getParent());
            Files.writeString(file, actual);
            return;
        }

        if (!Files.isRegularFile(file)) {
            fail("No stored file " + file + ". Run the tests once with -PwriteStoredFiles, look at the new file and commit it.");
        }

        assertEquals(Files.readString(file), actual, "differs from " + file);
    }

    /** Names of the files in a subfolder; none when it does not exist. */
    public static Set<String> names(String subfolder) throws IOException {
        Path folder = folder().resolve(subfolder);
        Set<String> names = new TreeSet<>();
        if (Files.isDirectory(folder)) {
            try (Stream<Path> files = Files.list(folder)) {
                files.forEach(file -> names.add(file.getFileName().toString()));
            }
        }

        return names;
    }
}
