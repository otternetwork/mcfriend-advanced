package net.donila.friend.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.RecordComponent;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

class BugReportLinkTest {
    private static final String TASK = "В шахте · За углём и железом";
    private static final String TASK_IN_ENGLISH = "In the mine · For coal and iron";
    /** The most a chat box takes after "/borya report ". */
    private static final int LONGEST_TYPED = 242;
    private static final List<String> MODS_57 = ReportMods.IDS.subList(0, 57);
    private static final String FAMILY = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67";
    private static final String FLAG = "\uD83C\uDDEF\uD83C\uDDF5";

    private static BugReportFacts facts(String gameVersion, String modVersion, String task, List<String> mods) {
        return new BugReportFacts(
            gameVersion, BugReportFacts.Loader.NEOFORGE, BugReportFacts.Side.DEDICATED, modVersion,
            BugReportFacts.Condition.AWAKE, task, new BugReportFacts.Share(14, 20), new BugReportFacts.Share(6, 10),
            new BugReportFacts.Share(3, 10), BugReportFacts.Mood.CALM, false, 1, mods
        );
    }

    private static BugReportFacts facts(List<String> mods) {
        return facts("1.21.1", "1.3.7-packmate", TASK, mods);
    }

    /** Reads the address as a browser does; fails on a field given twice. */
    private static Map<String, String> fields(String address) {
        assertTrue(address.startsWith(BugReportLink.FORM + "&"), address);
        assertTrue(address.length() <= BugReportLink.COPY_LIMIT, address);
        assertTrue(address.matches("[\\x21-\\x7E]+"), address);
        assertNull(URI.create(address).getFragment());
        Map<String, String> fields = new LinkedHashMap<>();
        for (String field : address.substring(address.indexOf('?') + 1).split("&")) {
            String[] parts = field.split("=", -1);
            assertEquals(2, parts.length, field);
            String value = URLDecoder.decode(parts[1], StandardCharsets.UTF_8);
            assertFalse(value.contains("\uFFFD"), "half a character in " + field);
            assertNull(fields.put(parts[0], value), field);
        }
        assertEquals("bug.yml", fields.get("template"));
        return fields;
    }

    @Test
    void everyFieldComesBack() {
        Map<String, String> fields = fields(BugReportLink.toCopy(facts(List.of("jade", "create")), "Борис стоит"));
        assertEquals("[Bug] Борис стоит", fields.get("title"));
        assertEquals("1.21.1 NeoForge", fields.get("target"));
        assertEquals("1.3.7-packmate", fields.get("mod_version"));
        assertEquals("Dedicated server / Выделенный сервер", fields.get("side"));
        assertEquals("Борис стоит", fields.get("what"));
        assertEquals("create, jade", fields.get("mods"));
        assertEquals("""
            Borya: awake
            Doing: In the mine · For coal and iron
            Health: 14/20
            Hunger: 6/10
            Energy: 3/10
            Mood: calm
            Game: Minecraft 1.21.1, NeoForge, dedicated server, Borya 1.3.7-packmate""", fields.get("borya"));
    }

    @Test
    void textComesBackAsTyped() {
        for (String text : List.of("Боря не берёт железо, ёлки", "ボリャが鉱石を拾わない", "\uD83D\uDE3A" + FAMILY,
            "100% & more #5 + a=b ?template=other.yml&what=x \"quotes\" \\")) {
            Map<String, String> fields = fields(BugReportLink.toCopy(facts(MODS_57), text));
            assertEquals(text, fields.get("what"));
            assertEquals("[Bug] " + text, fields.get("title"));
        }
    }

    @Test
    void withoutTextTheFormAsks() {
        Map<String, String> fields = fields(BugReportLink.toCopy(facts(MODS_57), " \n "));
        assertEquals("[Bug] ", fields.get("title"));
        assertFalse(fields.containsKey("what"));
    }

    @Test
    void textIsCleaned() {
        assertEquals("a b c d", BugReportLink.clean("a\r\nb\nc\td"));
        assertEquals("abc", BugReportLink.clean("\u0000a\u0007b\u001B\u007Fc\u0085"));
        assertEquals("red text", BugReportLink.clean("§cred §ltext§"));
        assertEquals("abc", BugReportLink.clean("a\u202Eb\u2066c\u2069"));
        assertEquals("ab", BugReportLink.clean("a\uD83Db\uDE3A"));
        assertEquals("ask @\u200Bsomeone", BugReportLink.clean("ask @someone"));
        assertEquals(FAMILY, BugReportLink.clean(FAMILY));
    }

    @Test
    void theCopiedAddressHoldsWhatFitsIntoTheChat() {
        for (String character : List.of("a", "ё", "鉱")) {
            String text = character.repeat(LONGEST_TYPED);
            Map<String, String> fields = fields(BugReportLink.toCopy(facts(MODS_57), text));
            assertEquals(text, fields.get("what"));
            assertTrue(fields.get("borya").contains("Health: "));
        }
    }

    @Test
    void theOpenedAddressIsShort() {
        assertEquals(String.join(", ", MODS_57), fields(toOpen(facts(MODS_57), "")).get("mods"));

        Map<String, String> latin = fields(toOpen(facts(MODS_57), "a".repeat(LONGEST_TYPED)));
        assertEquals("a".repeat(LONGEST_TYPED), latin.get("what"));

        Map<String, String> cyrillic = fields(toOpen(facts(MODS_57), "ё".repeat(LONGEST_TYPED)));
        assertEquals("ё".repeat(LONGEST_TYPED), cyrillic.get("what"));
        assertEquals("[Bug] ", cyrillic.get("title"));
        assertEquals("+57 mods", cyrillic.get("mods"));

        Map<String, String> japanese = fields(toOpen(facts(MODS_57), "鉱".repeat(LONGEST_TYPED)));
        assertTrue(japanese.get("what").matches("鉱{150,}\\.\\.\\."), japanese.get("what"));
        assertEquals("[Bug] ", japanese.get("title"));
        assertEquals("+57 mods", japanese.get("mods"));
    }

    private static String toOpen(BugReportFacts facts, String text) {
        String address = BugReportLink.toOpen(facts, text);
        assertTrue(BugReportLink.ours(address), address);
        return address;
    }

    @Test
    void tooLongLosesModsThenTitleThenStateThenText() {
        Set<String> steps = new LinkedHashSet<>();
        for (int length = 1; length < 1000; length++) {
            String text = "鉱".repeat(length);
            Map<String, String> fields = fields(BugReportLink.toCopy(facts(ReportMods.IDS), text));
            String mods = fields.get("mods");
            boolean allMods = mods.equals(String.join(", ", ReportMods.IDS));
            boolean noMods = mods.equals("+" + ReportMods.IDS.size() + " mods");
            boolean fullState = fields.get("borya").contains("Health: ");
            boolean title = !fields.get("title").equals("[Bug] ");
            boolean wholeText = fields.get("what").equals(text);
            assertTrue(fields.get("borya").contains("Doing: " + TASK_IN_ENGLISH + "\nGame: ") || fullState);
            assertTrue(wholeText || fields.get("what").matches("鉱+\\.\\.\\."));
            steps.add((allMods ? "all mods" : noMods ? "no mods" : "some mods") + (title ? ", title" : "")
                + (fullState ? ", state" : "") + (wholeText ? ", text" : ""));
        }
        assertEquals(List.of("all mods, title, state, text", "some mods, title, state, text",
            "no mods, title, state, text", "no mods, state, text", "no mods, text", "no mods"), List.copyOf(steps));
    }

    @Test
    void droppedModsAreCounted() {
        String mods = fields(BugReportLink.toCopy(facts(ReportMods.IDS), "鉱".repeat(260))).get("mods");
        String[] kept = mods.substring(0, mods.indexOf(", +")).split(", ");
        assertTrue(mods.endsWith(", +" + (ReportMods.IDS.size() - kept.length) + " more"), mods);
    }

    @Test
    void neverCutsACharacter() {
        for (String character : List.of(FAMILY, FLAG, "e\u0301", "\uD83D\uDE3A")) {
            for (String shift : List.of("", "a", "ab", "abc")) {
                String what = fields(BugReportLink.toCopy(facts(MODS_57), shift + character.repeat(2000))).get("what");
                String whole = what.substring(shift.length(), what.length() - BugReportLink.CUT.length());
                assertTrue(what.endsWith("..."), what);
                assertEquals(character.repeat(whole.length() / character.length()), whole);
            }
        }
    }

    @Test
    void titleTakesSixtyCharacters() {
        String title = fields(BugReportLink.toCopy(facts(List.of()), FLAG.repeat(61))).get("title");
        assertEquals("[Bug] " + FLAG.repeat(60), title);
    }

    /** Whatever a caller mistakes for a version, a task or a mod: none of it is on the public page. */
    @Test
    void secretsStayOut() {
        List<String> secrets = List.of("Steve_77", "-123 64 987", "World of Steve", "192.168.0.1:25565", "192.168.0.1",
            "play.example.org", "sk-test-0123456789", "C:\\Users\\Steve\\.minecraft", "/home/steve/.minecraft",
            "minecraft:the_nether", "Идёт к Steve_77");
        for (String secret : secrets) {
            for (String text : List.of("", "стоит у печки", "鉱".repeat(1000))) {
                Map<String, String> fields =
                    fields(BugReportLink.toCopy(facts(secret, secret, secret, List.of(secret, "jade")), text));
                fields.forEach((field, value) -> assertFalse(value.contains(secret), field + ": " + value));
                assertTrue(fields.get("borya").contains("Doing: another task"));
                assertEquals("unknown", fields.get("mod_version"));
                assertFalse(fields.containsKey("target"));
            }
            String typed = fields(BugReportLink.toCopy(facts(List.of()), "у меня " + secret)).get("what");
            assertEquals("у меня " + secret, typed, "the player's own words stay");
        }
    }

    @Test
    void modsAreSortedAndNamedOnce() {
        assertEquals(List.copyOf(new TreeSet<>(ReportMods.IDS)), ReportMods.IDS);
    }

    /** A new component needs a look at what it can tell about the player: then change this list. */
    @Test
    void factsHoldNothingPersonal() {
        List<String> names = Arrays.stream(BugReportFacts.class.getRecordComponents())
            .map(RecordComponent::getName).toList();
        assertEquals(List.of("gameVersion", "loader", "side", "modVersion", "condition", "doing", "health", "hunger",
            "energy", "mood", "fromOutside", "boryas", "mods"), names);
    }

    @Test
    void versionsOfOurBuildsAreKnown() {
        for (String version : List.of("1.3.7-packmate", "1.3.7-dev+0bab69d1", "dev+f9f3d1c0", "1.3.7")) {
            assertEquals(version, facts("1.20.1", version, "", List.of()).modVersion());
        }
    }

    @Test
    void clientOpensOnlyOurForm() {
        assertTrue(BugReportLink.ours(BugReportLink.toOpen(facts(MODS_57), "")));
        for (String other : Arrays.asList(null, "", "https://example.org/", "file:///C:/Windows/notepad.exe",
            "http://github.com/otternetwork/mcfriend-advanced/issues/new?template=bug.yml&title=a",
            "https://github.com@example.org/otternetwork/mcfriend-advanced/issues/new?template=bug.yml&title=a",
            "https://github.com/someone/mcfriend-advanced/issues/new?template=bug.yml&title=a",
            BugReportLink.FORM, BugReportLink.FORM + ".evil&title=a",
            BugReportLink.FORM + "&what=" + "a".repeat(BugReportLink.OPEN_LIMIT))) {
            assertFalse(BugReportLink.ours(other), other);
        }
    }

    @Test
    void fromOutsideSaysWhatItCannotSee() {
        BugReportFacts seen = new BugReportFacts(
            "1.20.1", BugReportFacts.Loader.FORGE, BugReportFacts.Side.LAN, "1.3.7-packmate",
            BugReportFacts.Condition.NOT_KNOWN, "", new BugReportFacts.Share(20, 20), null, null, null, true, 2, List.of()
        );
        assertEquals("""
            Borya: not known from here
            Boryas loaded: 2
            Health: 20/20
            Hunger, energy, mood, task: not visible from the settings
            Game: Minecraft 1.20.1, Forge, opened to friends, Borya 1.3.7-packmate""",
            fields(BugReportLink.toCopy(seen, "")).get("borya"));
    }

    @Test
    void withoutAWorldThereIsNoSide() {
        BugReportFacts titleScreen = new BugReportFacts("1.21.1", BugReportFacts.Loader.FABRIC, null, "1.3.7-packmate",
            BugReportFacts.Condition.NO_WORLD, "", null, null, null, null, false, 0, List.of());
        Map<String, String> fields = fields(BugReportLink.toCopy(titleScreen, ""));
        assertFalse(fields.containsKey("side"));
        assertEquals("No world open\nGame: Minecraft 1.21.1, Fabric, Borya 1.3.7-packmate", fields.get("borya"));
    }

    /** The form on GitHub and the code must know the same fields and options, or a value is silently dropped there. */
    @Test
    void theFormHasEveryFieldAndOption() throws IOException {
        List<String> form = Files.readAllLines(form()).stream().map(String::trim).toList();
        for (String field : fields(BugReportLink.toCopy(facts(MODS_57), "text")).keySet()) {
            if (!field.equals("template") && !field.equals("title")) {
                assertTrue(form.contains("id: " + field), field);
            }
        }
        for (BugReportFacts.Side side : BugReportFacts.Side.values()) {
            assertTrue(form.contains("- " + side.option), side.option);
        }
        for (String target : List.of("1.21.1 Fabric", "1.21.1 NeoForge", "1.21.1 Forge", "1.20.1 Forge",
            "1.20.1 NeoForge")) {
            assertTrue(form.contains("- " + target), target);
            BugReportFacts.Loader.named(target.substring(target.indexOf(' ') + 1));
        }
    }

    private static Path form() {
        String storedFiles = System.getProperty("mcfriend.storedFiles");
        assertNotNull(storedFiles);
        for (Path folder = Path.of(storedFiles); folder != null; folder = folder.getParent()) {
            Path form = folder.resolve(".github/ISSUE_TEMPLATE/bug.yml");
            if (Files.exists(form)) {
                return form;
            }
        }
        throw new IllegalStateException("no bug.yml above " + storedFiles);
    }
}
