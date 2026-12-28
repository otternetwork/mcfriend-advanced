package net.donila.friend.talk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import net.donila.friend.GameBootstrap;
import net.donila.friend.McFriend;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** A line file nobody registered is never read: Borya stays silent and nothing says why. */
class LineFilesTest {
    /** Mods whose creatures have line files, named modid_entity.md. */
    private static final Set<String> CREATURE_MODS = Set.of("alexscaves", "ars_nouveau", "guardvillagers", "mekanism",
        "minecolonies", "occultism", "quark", "scguns");
    /** minecraft: creatures the game version under test may not have: later versions or Vanilla Backport add them. */
    private static final Set<String> LATER_CREATURES = Set.of("happy_ghast", "armadillo");
    /** Left over from the original mod, unused on purpose. */
    private static final String UNUSED = "alive";
    private static final String GROUP = "группа ";

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    @Test
    void everyLineFileIsRead() throws Exception {
        URL list = LineFilesTest.class.getClassLoader().getResource("assets/mcfriend/lines/mod_things.json");
        assertNotNull(list);
        List<String> names = new ArrayList<>();
        Set<String> groups = new HashSet<>();
        try (Stream<Path> files = Files.list(Path.of(list.toURI()).getParent())) {
            for (Path file : files.filter(path -> path.toString().endsWith(".md")).toList()) {
                names.add(file.getFileName().toString().replace(".md", ""));
                groups.addAll(groups(file));
            }
        }

        names.removeIf(name -> UNUSED.equals(name) || groups.contains(name) || registered(McFriend.id(name)) || creature(name));
        assertEquals(List.of(), names, "line files that Lines.java never reads");
    }

    @Test
    void thingsHaveLinesForTheFirstSightAndForSmallTalk() throws Exception {
        Lines.load();
        Set<String> firstSight = Set.of("новое");
        try (InputStream list = LineFilesTest.class.getClassLoader().getResourceAsStream("assets/mcfriend/lines/mod_things.json")) {
            for (JsonElement thing : JsonParser.parseReader(new InputStreamReader(list, StandardCharsets.UTF_8)).getAsJsonArray()) {
                ResourceLocation kind = McFriend.id(thing.getAsJsonObject().get("line").getAsString());
                Set<String> surprises = Lines.text(kind, "новое");
                assertFalse(surprises.isEmpty(), kind + " has no line for the first sight");
                Met met = new Met();
                RandomSource random = RandomSource.create(1L);
                for (int i = 0; i < 50; i++) {
                    assertTrue(surprises.contains(Lines.aboutIt(kind, null, met, random, firstSight, firstSight).text()), kind.toString());
                    Lines.Phrase opinion = Lines.aboutIt(kind, null, met, random);
                    assertFalse(opinion.empty() || surprises.contains(opinion.text()), kind.toString());
                }
            }
        }
    }

    private static List<String> groups(Path file) throws IOException {
        return Files.readAllLines(file).stream().map(String::trim).filter(line -> line.startsWith(GROUP))
            .map(line -> line.substring(GROUP.length()).trim()).toList();
    }

    private static boolean registered(ResourceLocation kind) {
        return Lines.notBeast(kind) || Lines.FLOWERS.contains(kind) || Lines.FOOD.contains(kind);
    }

    private static boolean creature(String name) {
        return LATER_CREATURES.contains(name) || CREATURE_MODS.stream().anyMatch(mod -> name.startsWith(mod + "_"))
            || BuiltInRegistries.ENTITY_TYPE.containsKey(ResourceLocation.tryParse(name));
    }
}
