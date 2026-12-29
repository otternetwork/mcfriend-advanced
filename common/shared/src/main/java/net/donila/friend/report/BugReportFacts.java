package net.donila.friend.report;

import java.util.List;
import java.util.regex.Pattern;
import net.donila.friend.talk.Language;

/**
 * Everything the game itself puts into a bug report; the report is a public page. There is no field for a name, a
 * position, a world, a server, a path or a setting, and the constructor lets only known values through: whatever a
 * caller passes by mistake doesn't reach the address.
 *
 * @param side null when no world is open
 * @param doing takes the Russian line of {@code TaskLine} and holds its English text; empty when unknown to the caller
 * @param health null when it can't be read, like {@code hunger}, {@code energy} and {@code mood}
 * @param fromOutside read on a client of someone else's server, which doesn't know hunger, energy, mood and task
 * @param boryas how many are loaded
 */
public record BugReportFacts(
    String gameVersion, Loader loader, Side side, String modVersion, Condition condition, String doing, Share health,
    Share hunger, Share energy, Mood mood, boolean fromOutside, int boryas, List<String> mods
) {
    static final String UNKNOWN = "unknown";
    static final String ANOTHER_TASK = "another task";
    private static final Pattern GAME_VERSION = Pattern.compile("\\d{1,3}\\.\\d{1,3}(\\.\\d{1,3})?");
    /** {@code 1.3.7-packmate}, {@code 1.3.7-dev+0bab69d1}, {@code dev+0bab69d1}. */
    private static final Pattern MOD_VERSION =
        Pattern.compile("(dev|\\d{1,3}\\.\\d{1,3}(\\.\\d{1,3})?)([-+][0-9A-Za-z.+-]{1,40})?");

    public BugReportFacts {
        gameVersion = known(GAME_VERSION, gameVersion);
        modVersion = known(MOD_VERSION, modVersion);
        doing = knownTask(doing);
        mods = ReportMods.installed(mods::contains);
    }

    private static String known(Pattern form, String version) {
        return version != null && form.matcher(version).matches() ? version : UNKNOWN;
    }

    /** Another mod can name a task as it likes, so only lines of our own dictionary are told. */
    private static String knownTask(String line) {
        if (line == null || line.isEmpty()) {
            return "";
        }
        String english = Language.lookup(Language.FALLBACK, line);
        return english == null ? ANOTHER_TASK : english;
    }

    public enum Loader {
        FABRIC("Fabric"),
        FORGE("Forge"),
        NEOFORGE("NeoForge");

        /** As in the dropdown {@code target} of the form and in {@code Platform.loaderName()}. */
        final String label;

        Loader(String label) {
            this.label = label;
        }

        public static Loader named(String name) {
            for (Loader loader : values()) {
                if (loader.label.equals(name)) {
                    return loader;
                }
            }
            throw new IllegalArgumentException("unknown loader " + name);
        }
    }

    public enum Side {
        SINGLEPLAYER("Singleplayer / Одиночная игра", "singleplayer"),
        LAN("Opened to friends (LAN, Essential and similar) / Мир, открытый для друзей", "opened to friends"),
        DEDICATED("Dedicated server / Выделенный сервер", "dedicated server");

        /** Exactly the option of the dropdown {@code side} of the form. */
        final String option;
        final String words;

        Side(String option, String words) {
            this.option = option;
            this.words = words;
        }
    }

    public enum Condition {
        AWAKE("Borya: awake"),
        ASLEEP("Borya: asleep"),
        FAINTED("Borya: fainted"),
        UNCONSCIOUS("Borya: unconscious"),
        DEAD("Borya: dead"),
        NOT_KNOWN("Borya: not known from here"),
        NOT_FOUND("Borya: not found"),
        UNREADABLE("Borya: could not be read"),
        NO_WORLD("No world open");

        final String line;

        Condition(String line) {
            this.line = line;
        }
    }

    public enum Mood {
        CALM("calm"),
        TIRED("tired"),
        EXHAUSTED("exhausted"),
        ANGRY("angry");

        final String word;

        Mood(String word) {
            this.word = word;
        }
    }

    /** {@code 14/20}. */
    public record Share(int now, int most) {
        @Override
        public String toString() {
            return this.now + "/" + this.most;
        }
    }
}
