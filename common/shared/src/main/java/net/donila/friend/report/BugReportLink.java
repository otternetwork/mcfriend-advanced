package net.donila.friend.report;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The address of our GitHub bug form with the facts and the player's text filled in. Only builds the address: nothing
 * is published until the player opens it and presses Submit there. The keys are the ids of the fields in
 * {@code .github/ISSUE_TEMPLATE/bug.yml}.
 */
public final class BugReportLink {
    static final String FORM =
        "https://github.com/otternetwork/mcfriend-advanced/issues/new?template=bug.yml";
    /** Of the finished, percent-encoded address. Windows may refuse to open more than about 2083 characters. */
    static final int OPEN_LIMIT = 2000;
    static final int COPY_LIMIT = 4000;
    static final String TITLE = "[Bug] ";
    static final int TITLE_CHARACTERS = 60;
    static final String CUT = "...";
    private static final String ZERO_WIDTH_SPACE = "\u200B";
    /** What a reader sees as one character: an emoji family or a flag is several code points. */
    private static final Pattern CHARACTER = Pattern.compile("\\X");
    private static final Pattern LINE_BREAK_OR_TAB = Pattern.compile("\\R|\\t");
    private static final Pattern COLOR_CODE = Pattern.compile("§[0-9a-fk-orxA-FK-ORX]?");

    private BugReportLink() {
    }

    /** True for an address made here: the client opens no other. */
    public static boolean ours(String address) {
        return address != null && address.startsWith(FORM + "&") && address.length() <= OPEN_LIMIT;
    }

    /** For a click: short enough for every system. */
    public static String toOpen(BugReportFacts facts, String typed) {
        return address(facts, typed, OPEN_LIMIT);
    }

    /** For the clipboard: what a player pastes into a browser can be longer. */
    public static String toCopy(BugReportFacts facts, String typed) {
        return address(facts, typed, COPY_LIMIT);
    }

    /** Too long: first the mods go one by one, then the title, then most of Borya's state, last the end of the text. */
    private static String address(BugReportFacts facts, String typed, int limit) {
        String text = clean(typed);
        int allMods = facts.mods().size();
        String address = build(facts, title(text), text, state(facts), mods(facts, allMods));
        for (int kept = allMods - 1; kept >= 0 && address.length() > limit; kept--) {
            address = build(facts, title(text), text, state(facts), mods(facts, kept));
        }
        if (address.length() > limit) {
            address = build(facts, TITLE, text, state(facts), mods(facts, 0));
        }
        if (address.length() > limit) {
            address = build(facts, TITLE, text, shortState(facts), mods(facts, 0));
        }
        if (address.length() > limit) {
            int over = address.length() - limit;
            String cut = cut(text, encoded(text).length() - over);
            address = build(facts, TITLE, cut, shortState(facts), mods(facts, 0));
        }
        return address;
    }

    private static String build(BugReportFacts facts, String title, String text, String state, String mods) {
        StringBuilder address = new StringBuilder(FORM);
        add(address, "title", title);
        if (!BugReportFacts.UNKNOWN.equals(facts.gameVersion())) {
            add(address, "target", facts.gameVersion() + " " + facts.loader().label);
        }
        add(address, "mod_version", facts.modVersion());
        add(address, "side", facts.side() == null ? "" : facts.side().option);
        add(address, "what", text);
        add(address, "borya", state);
        add(address, "mods", mods);
        return address.toString();
    }

    private static void add(StringBuilder address, String field, String value) {
        if (!value.isEmpty()) {
            address.append('&').append(field).append('=').append(encoded(value));
        }
    }

    private static String encoded(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String title(String text) {
        Matcher character = CHARACTER.matcher(text);
        int end = 0;
        for (int count = 0; count < TITLE_CHARACTERS && character.find(); count++) {
            end = character.end();
        }
        return TITLE + text.substring(0, end);
    }

    private static String state(BugReportFacts facts) {
        List<String> lines = new ArrayList<>();
        lines.add(facts.condition().line);
        if (facts.boryas() > 1) {
            lines.add("Boryas loaded: " + facts.boryas());
        }
        if (!facts.doing().isEmpty()) {
            lines.add("Doing: " + facts.doing());
        }
        if (facts.health() != null) {
            lines.add("Health: " + facts.health());
        }
        if (facts.hunger() != null) {
            lines.add("Hunger: " + facts.hunger());
        }
        if (facts.energy() != null) {
            lines.add("Energy: " + facts.energy());
        }
        if (facts.mood() != null) {
            lines.add("Mood: " + facts.mood().word);
        }
        if (facts.fromOutside()) {
            lines.add("Hunger, energy, mood, task: not visible from the settings");
        }
        lines.add(game(facts));
        return String.join("\n", lines);
    }

    private static String shortState(BugReportFacts facts) {
        String doing = facts.doing().isEmpty() ? "" : "Doing: " + facts.doing() + "\n";
        return facts.condition().line + "\n" + doing + game(facts);
    }

    /** Repeats the dropdowns as text: GitHub doesn't promise that an address can fill them. */
    private static String game(BugReportFacts facts) {
        String side = facts.side() == null ? "" : ", " + facts.side().words;
        return "Game: Minecraft " + facts.gameVersion() + ", " + facts.loader().label + side
            + ", Borya " + facts.modVersion();
    }

    private static String mods(BugReportFacts facts, int kept) {
        List<String> all = facts.mods();
        if (kept == all.size()) {
            return String.join(", ", all);
        }
        return kept == 0 ? "+" + all.size() + " mods"
            : String.join(", ", all.subList(0, kept)) + ", +" + (all.size() - kept) + " more";
    }

    /** The beginning of the text, at most {@code room} long once encoded, the ellipsis included. */
    private static String cut(String text, int room) {
        int left = room - encoded(CUT).length();
        int end = 0;
        Matcher character = CHARACTER.matcher(text);
        while (character.find()) {
            left -= encoded(character.group()).length();
            if (left < 0) {
                break;
            }
            end = character.end();
        }
        return text.substring(0, end) + CUT;
    }

    /**
     * The player's text without what can't be seen on the page or changes how it reads: control characters, color
     * codes, direction overrides, halves of characters. A zero-width space after "@" keeps GitHub from notifying a
     * stranger of that name.
     */
    static String clean(String typed) {
        StringBuilder kept = new StringBuilder();
        LINE_BREAK_OR_TAB.matcher(typed).replaceAll(" ").codePoints()
            .filter(BugReportLink::readable)
            .forEach(kept::appendCodePoint);
        return COLOR_CODE.matcher(kept).replaceAll("").replace("@", "@" + ZERO_WIDTH_SPACE).strip();
    }

    private static boolean readable(int character) {
        int type = Character.getType(character);
        boolean directionOverride = character >= 0x202A && character <= 0x202E
            || character >= 0x2066 && character <= 0x2069;
        return type != Character.CONTROL && type != Character.SURROGATE && !directionOverride;
    }
}
