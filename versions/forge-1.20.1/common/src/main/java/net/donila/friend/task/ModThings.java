package net.donila.friend.task;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.home.HomeMemory;
import net.donila.friend.module.FriendModule;
import net.donila.friend.module.FriendModules;
import net.donila.friend.talk.AmbientTalk;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.Remark;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;

/**
 * Боря замечает вещи других модов: холодильник, путевой камень, алтарь. Новому виду удивляется один раз (строка с
 * меткой [новое]), о знакомом иногда говорит между делом вместо мысли вслух ({@link AmbientTalk}). Что уже стояло
 * вокруг него и дома до загрузки, знакомо молча. Решения - в {@link ThingMemory}.
 *
 * <p>Какие блоки - {@code assets/mcfriend/lines/mod_things.json}, один на обе версии игры; незнакомые id
 * пропускаются, а если ни одного блока из списка в игре нет, Боря ничего не ищет. Поле "off" - свойства блока, при
 * которых он не работает (хранилище без энергии): тогда Боря его не замечает.
 */
public final class ModThings implements FriendModule {
    public static final String ID = "mod_things";
    private static final String LIST = "assets/mcfriend/lines/mod_things.json";
    private static final String NEW = "новое";
    private static final int EVERY = 40;
    private static final int NOTICES = 8;
    private static final int TALKS = 10;
    private static final int HOME = 16;
    /** Как часто смотреть, что нового стоит дома, пока он в другом месте. */
    private static final int HOME_EVERY = 1200;
    private static final double PLAYER_NEAR = 12.0;
    /** Видна ли вещь, проверяется у стольких ближайших блоков вида. */
    private static final int LOOKS_AT = 4;
    /** Из стольких реплик между делом одна - о вещи рядом. */
    private static final int SHARE = 3;
    private static final Map<Block, Thing> THINGS = new IdentityHashMap<>();

    /** Вид: имя файла реплик и свойства выключенного блока (имя свойства - значение). */
    private record Thing(String kind, Map<String, String> off) {
        boolean works(BlockState state) {
            for (Map.Entry<String, String> one : this.off.entrySet()) {
                Property<?> property = state.getBlock().getStateDefinition().getProperty(one.getKey());
                if (property != null && one.getValue().equals(valueName(state, property))) {
                    return false;
                }
            }

            return true;
        }

        private static <T extends Comparable<T>> String valueName(BlockState state, Property<T> property) {
            return property.getName(state.getValue(property));
        }
    }

    /** Тема реплики между делом. */
    public record Topic(String kind, ResourceLocation lines, Lines.Phrase phrase, Vec3 point) {
    }

    private ModThings() {
    }

    public static void register() {
        FriendModules.register(ID, null, ModThings::new);
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public void serverStarted() {
        THINGS.clear();
        try (InputStream in = ModThings.class.getClassLoader().getResourceAsStream(LIST)) {
            if (in == null) {
                McFriend.LOGGER.warn("Вещи модов: нет файла {}", LIST);
                return;
            }

            read(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException trouble) {
            THINGS.clear();
            McFriend.LOGGER.warn("Вещи модов: {} не прочитался", LIST, trouble);
        }
    }

    private static void read(Reader list) {
        for (JsonElement one : JsonParser.parseReader(list).getAsJsonArray()) {
            JsonObject entry = one.getAsJsonObject();
            Map<String, String> off = new LinkedHashMap<>();
            if (entry.has("off")) {
                entry.getAsJsonObject("off").entrySet()
                    .forEach(property -> off.put(property.getKey(), property.getValue().getAsString()));
            }

            Thing thing = new Thing(entry.get("line").getAsString(), off);
            for (JsonElement block : entry.getAsJsonArray("blocks")) {
                ResourceLocation id = ResourceLocation.tryParse(block.getAsString());
                if (id != null) {
                    BuiltInRegistries.BLOCK.getOptional(id).ifPresent(found -> THINGS.put(found, thing));
                }
            }
        }
    }

    @Override
    public void tick(BoryaEntity borya) {
        ThingMemory memory = borya.modThings();
        if (memory.speech != null) {
            if (borya.bubble().my(memory.speech)) {
                borya.eyes().feet(memory.lookAt, true);
            } else {
                memory.speech = null;
                memory.lookAt = null;
            }
        }

        if (borya.tickCount % EVERY != 0 || THINGS.isEmpty() || borya.perished()) {
            return;
        }

        boolean homePending = this.settle(borya, memory);
        if (borya.tickCount % HOME_EVERY == 0) {
            this.lookHome(borya, memory);
        }

        Map<String, List<BlockPos>> found = scan(borya.level(), borya.blockPosition(), NOTICES,
            state -> working(state, memory, false));
        if (found.isEmpty()) {
            return;
        }

        boolean free = memory.settled() && !homePending && free(borya);
        Map<String, BlockPos> seen = free ? seen(borya, found) : Map.of();
        List<ThingMemory.Sighting> sightings = new ArrayList<>();
        found.keySet().forEach(kind -> sightings.add(new ThingMemory.Sighting(kind, seen.containsKey(kind))));
        String surprise = memory.notice(sightings, free);
        if (surprise == null) {
            memory.standing(found.keySet(), borya.level().getGameTime());
            return;
        }

        Object speech = new Object();
        if (Remark.say2(borya, McFriend.id(surprise), speech, Set.of(NEW), Set.of(NEW))) {
            memory.said(surprise, borya.level().getGameTime());
            memory.speech = speech;
            memory.lookAt = Vec3.atCenterOf(seen.get(surprise));
        }
    }

    /**
     * Что уже стоит вокруг него и дома, знакомо без слов: после загрузки и когда дом сменился.
     *
     * @return он у дома, а дом ещё не весь загружен: удивляться там рано
     */
    private boolean settle(BoryaEntity borya, ThingMemory memory) {
        Level level = borya.level();
        if (!memory.lookedAround) {
            memory.lookedAround = true;
            memory.learn(scan(level, borya.blockPosition(), HOME, state -> THINGS.containsKey(state.getBlock())).keySet());
        }

        HomeMemory.Home home = borya.home().primaryHome() != null ? borya.home().primaryHome() : borya.home().temporaryHome();
        if (home == null) {
            memory.homeSeen = null;
            memory.settle();
            return false;
        }

        Vec3 centre = new Vec3(home.x(), (home.lower() + home.top()) / 2.0, home.z());
        // Дом уточняется по ходу жизни на пару блоков - это тот же дом.
        if (memory.homeSeen != null && memory.homeSeen.distanceTo(centre) <= HOME) {
            return false;
        }

        BlockPos middle = BlockPos.containing(centre);
        if (!loaded(level, middle, HOME)) {
            return borya.position().distanceTo(centre) <= HOME + NOTICES * 2;
        }

        memory.learn(scan(level, middle, HOME, state -> THINGS.containsKey(state.getBlock())).keySet());
        memory.homeSeen = centre;
        memory.settle();
        return false;
    }

    /** Новое дома, чего он ещё не видел, скоро станет знакомым: хозяева этим уже пользуются. */
    private void lookHome(BoryaEntity borya, ThingMemory memory) {
        if (memory.homeSeen == null) {
            return;
        }

        BlockPos middle = BlockPos.containing(memory.homeSeen);
        memory.standing(scan(borya.level(), middle, HOME, state -> working(state, memory, false)).keySet(), borya.level().getGameTime());
    }

    private static boolean free(BoryaEntity borya) {
        return !borya.isSleeping() && !borya.inFaint() && !borya.bubble().say() && !borya.angry()
            && borya.getTarget() == null && !borya.enemy().alert() && !borya.runsAwayNow() && !borya.fleeing()
            && !borya.ordered() && borya.tasks().withoutDoes() && !(borya.tasks().current() instanceof Blocks)
            && borya.level().getNearestPlayer(borya, PLAYER_NEAR) != null;
    }

    /** Знакомая вещь рядом как тема реплики между делом; null - говорить о другом. */
    public static Topic topic(BoryaEntity borya) {
        ThingMemory memory = borya.modThings();
        if (THINGS.isEmpty() || !FriendModules.enabled(ID) || !AmbientTalk.enabled() || !memory.knowsAnything()
            || borya.getRandom().nextInt(SHARE) != 0) {
            return null;
        }

        Map<String, List<BlockPos>> found = scan(borya.level(), borya.blockPosition(), TALKS,
            state -> working(state, memory, true));
        Map<String, BlockPos> seen = seen(borya, found);
        List<String> topics = memory.topics(seen.keySet(), borya.level().getGameTime());
        if (topics.isEmpty()) {
            return null;
        }

        String kind = topics.get(borya.getRandom().nextInt(topics.size()));
        ResourceLocation lines = McFriend.id(kind);
        // Строки [новое] сюда не попадают: метки нет среди переданных.
        Lines.Phrase phrase = Lines.aboutIt(lines, borya, borya.met(), borya.getRandom());
        return phrase.empty() ? null : new Topic(kind, lines, phrase, Vec3.atCenterOf(seen.get(kind)));
    }

    /** Между делом сказано: о вещи или (null) о другом. */
    public static void talked(BoryaEntity borya, Topic topic) {
        if (topic == null) {
            borya.modThings().saidOther();
        } else {
            borya.modThings().said(topic.kind(), borya.level().getGameTime());
        }
    }

    /** Вещь из списка, включённая, знакомая ему (known) или ещё нет. */
    private static boolean working(BlockState state, ThingMemory memory, boolean known) {
        Thing thing = THINGS.get(state.getBlock());
        return thing != null && memory.knows(thing.kind()) == known && thing.works(state);
    }

    /** Виды, которые Боря видит, и ближайший видимый блок каждого. */
    private static Map<String, BlockPos> seen(BoryaEntity borya, Map<String, List<BlockPos>> found) {
        Map<String, BlockPos> seen = new LinkedHashMap<>();
        found.forEach((kind, places) -> {
            for (BlockPos place : places.subList(0, Math.min(LOOKS_AT, places.size()))) {
                if (Sights.sawCell(borya, place)) {
                    seen.put(kind, place);
                    break;
                }
            }
        });
        return seen;
    }

    private static boolean loaded(Level level, BlockPos centre, int radius) {
        for (int chunkX = centre.getX() - radius >> 4; chunkX <= centre.getX() + radius >> 4; chunkX++) {
            for (int chunkZ = centre.getZ() - radius >> 4; chunkZ <= centre.getZ() + radius >> 4; chunkZ++) {
                if (level.getChunkSource().getChunkNow(chunkX, chunkZ) == null) {
                    return false;
                }
            }
        }

        return true;
    }

    /**
     * Блоки из списка вокруг centre по видам, от ближнего к дальнему. Секции, где таких блоков нет, отсеивает
     * палитра ({@code maybeHas}), как в {@link Sights#around}; незагруженные куски пропускаются.
     */
    private static Map<String, List<BlockPos>> scan(Level level, BlockPos centre, int radius, Predicate<BlockState> wanted) {
        List<BlockPos> places = new ArrayList<>();
        Map<BlockPos, String> kinds = new HashMap<>();
        int minY = Math.max(level.getMinBuildHeight(), centre.getY() - radius);
        int maxY = Math.min(level.getMaxBuildHeight() - 1, centre.getY() + radius);
        for (int chunkX = centre.getX() - radius >> 4; chunkX <= centre.getX() + radius >> 4; chunkX++) {
            for (int chunkZ = centre.getZ() - radius >> 4; chunkZ <= centre.getZ() + radius >> 4; chunkZ++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
                if (chunk == null) {
                    continue;
                }

                for (int sectionY = minY >> 4; sectionY <= maxY >> 4; sectionY++) {
                    LevelChunkSection section = chunk.getSection(chunk.getSectionIndexFromSectionY(sectionY));
                    if (section.hasOnlyAir() || !section.maybeHas(wanted)) {
                        continue;
                    }

                    int firstX = SectionPos.sectionToBlockCoord(chunkX);
                    int firstY = SectionPos.sectionToBlockCoord(sectionY);
                    int firstZ = SectionPos.sectionToBlockCoord(chunkZ);
                    for (int y = Math.max(minY, firstY); y <= Math.min(maxY, firstY + 15); y++) {
                        for (int x = Math.max(centre.getX() - radius, firstX); x <= Math.min(centre.getX() + radius, firstX + 15); x++) {
                            for (int z = Math.max(centre.getZ() - radius, firstZ); z <= Math.min(centre.getZ() + radius, firstZ + 15); z++) {
                                BlockState state = section.getBlockState(x & 15, y & 15, z & 15);
                                if (wanted.test(state)) {
                                    BlockPos place = new BlockPos(x, y, z);
                                    places.add(place);
                                    kinds.put(place, THINGS.get(state.getBlock()).kind());
                                }
                            }
                        }
                    }
                }
            }
        }

        places.sort(Comparator.comparingDouble(place -> place.distSqr(centre)));
        Map<String, List<BlockPos>> found = new LinkedHashMap<>();
        for (BlockPos place : places) {
            found.computeIfAbsent(kinds.get(place), any -> new ArrayList<>()).add(place);
        }

        return found;
    }
}
