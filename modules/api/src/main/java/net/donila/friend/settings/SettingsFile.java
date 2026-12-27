package net.donila.friend.settings;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.io.Writer;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import net.donila.friend.McFriend;
import net.donila.friend.platform.Platform;

public final class SettingsFile {
    private static SettingsFile client;

    public static SettingsFile client() {
        if (client == null) {
            client = new SettingsFile(Platform.get().configDir().resolve("mcfriend-client.properties"));
        }
        return client;
    }

    private final Path path;
    private final Properties values;

    public SettingsFile(Path path) {
        this(path, new Properties());
    }

    public SettingsFile(Path path, Properties defaults) {
        this.path = path;
        Properties loaded = new Properties(defaults);
        if (Files.isRegularFile(path)) {
            try (Reader reader = Files.newBufferedReader(path)) {
                loaded.load(reader);
            } catch (IllegalArgumentException e) {
                // A bad unicode escape (backslash-u) fails the whole load: read entry by entry, skip only the broken ones.
                McFriend.LOGGER.warn("Bad escape in settings {}, reading them line by line: {}", path, e.getMessage());
                loaded.clear();
                loadByLine(path, loaded);
            } catch (IOException e) {
                McFriend.LOGGER.warn("Could not read settings from {}", path, e);
                loaded.clear();
            }
        }
        this.values = loaded;
    }

    private static void loadByLine(Path path, Properties into) {
        List<String> lines;
        try {
            lines = Files.readAllLines(path);
        } catch (IOException e) {
            McFriend.LOGGER.warn("Could not read settings from {}", path, e);
            return;
        }
        StringBuilder entry = new StringBuilder();
        int firstLine = 0;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            boolean comment = entry.length() == 0 && isComment(line);
            if (entry.length() == 0) {
                firstLine = i + 1;
            }
            entry.append(line).append('\n');
            if (!comment && continues(line) && i + 1 < lines.size()) {
                continue;
            }
            loadEntry(path, into, entry.toString(), firstLine);
            entry.setLength(0);
        }
    }

    private static void loadEntry(Path path, Properties into, String entry, int firstLine) {
        try {
            into.load(new StringReader(entry));
        } catch (IOException | IllegalArgumentException e) {
            McFriend.LOGGER.warn("Skipped broken settings line {} in {}: {} ({})", firstLine, path, entry.trim(),
                e.getMessage());
        }
    }

    /** Java 8 (the 1.16.5 build compiles this module as Java 8): leading whitespace as Properties skips it. */
    private static boolean isComment(String line) {
        int start = 0;
        while (start < line.length() && isPropertiesWhitespace(line.charAt(start))) {
            start++;
        }
        return line.startsWith("#", start) || line.startsWith("!", start);
    }

    private static boolean isPropertiesWhitespace(char c) {
        return c == ' ' || c == '\t' || c == '\f';
    }

    /** An odd number of trailing backslashes continues the entry on the next line (Properties rules). */
    private static boolean continues(String line) {
        int backslashes = 0;
        for (int i = line.length() - 1; i >= 0 && line.charAt(i) == '\\'; i--) {
            backslashes++;
        }
        return backslashes % 2 == 1;
    }

    public String get(String key, String fallback) {
        return values.getProperty(key, fallback);
    }

    public void createIfMissing(Map<String, String> defaults) {
        if (Files.exists(path)) return;
        defaults.forEach((key, fallback) -> values.setProperty(key, get(key, fallback)));
        save();
    }

    public void set(String key, String value) {
        values.setProperty(key, value);
        save();
    }

    private void save() {
        try {
            Files.createDirectories(path.getParent());
            Path temporary = Files.createTempFile(path.getParent(), "mcfriend-", ".tmp");
            try {
                try (Writer writer = Files.newBufferedWriter(temporary)) {
                    values.store(writer, "McFriend");
                }
                try {
                    Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException e) {
            McFriend.LOGGER.warn("Could not save settings to {}", path, e);
        }
    }
}
