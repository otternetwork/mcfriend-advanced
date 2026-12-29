package net.donila.friend;

import static net.donila.friend.SavedTags.checkFlags;
import static net.donila.friend.SavedTags.checkRoundTrip;
import static net.donila.friend.SavedTags.sorted;

import java.util.UUID;
import net.donila.friend.entity.Appearance;
import net.donila.friend.entity.OwnLoading;
import net.donila.friend.home.Placed;
import net.donila.friend.home.Presence;
import net.donila.friend.home.StorageMarks;
import net.donila.friend.place.Book;
import net.donila.friend.task.Departure;
import net.donila.friend.wood.Chops;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.level.saveddata.SavedData;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The mod's files in the data folder of a world. WorldSaves is the part that differs between the game versions. The
 * names of the files are not covered: only a running world asks for them.
 */
class WorldSavesTest {
    private static final UUID ALEX = new UUID(12L, 34L);
    private static final UUID SAM = new UUID(56L, 78L);
    private static final long HERE = new BlockPos(-1200, -40, 3456).asLong();
    private static final long THERE = new BlockPos(17, 200, -90000).asLong();
    private static final long FAR = new BlockPos(5, 6, 7).asLong();

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    private static CompoundTag again(Class<? extends SavedData> type, CompoundTag saved)
        throws ReflectiveOperationException {
        return WorldSaves.save(WorldSaves.load(type, saved));
    }

    @Test
    void appearance() throws Exception {
        CompoundTag sample = new CompoundTag();
        sample.putBoolean("решено", true);
        sample.putBoolean("точно", true);
        checkRoundTrip("appearance", sample, saved -> again(Appearance.class, saved));
        checkFlags(sample, saved -> again(Appearance.class, saved), "решено", "точно");
    }

    @Test
    void departure() throws Exception {
        CompoundTag sample = new CompoundTag();
        sample.putBoolean("ушёл", true);
        checkRoundTrip("departure", sample, saved -> again(Departure.class, saved));
    }

    @Test
    void ownLoading() throws Exception {
        CompoundTag chunks = new CompoundTag();
        chunks.putLong(ALEX.toString(), 1000L);
        chunks.putLong(SAM.toString(), -2000L);
        CompoundTag sample = new CompoundTag();
        sample.put("borya", chunks);
        checkRoundTrip("own_loading", sample, saved -> again(OwnLoading.class, saved));
    }

    /** One array per chunk: HERE and THERE lie in different ones. */
    @Test
    void placedBlocks() throws Exception {
        ListTag cells = new ListTag();
        cells.add(new LongArrayTag(new long[]{HERE, new BlockPos(-1199, -41, 3457).asLong()}));
        cells.add(new LongArrayTag(new long[]{THERE}));
        CompoundTag sample = new CompoundTag();
        sample.put("cells", cells);
        sample.putLongArray("grown", new long[]{FAR, new BlockPos(8, 9, 10).asLong()});
        checkRoundTrip("placed", sorted(sample), saved -> sorted(again(Placed.class, saved)));
    }

    /** One cell per player: the three arrays belong together, so they can't be sorted for the comparison. */
    private static CompoundTag presence(UUID player, long cell, float seconds, long tick) {
        CompoundTag presence = new CompoundTag();
        presence.putUUID("player", player);
        presence.putLongArray("cells", new long[]{cell});
        presence.putIntArray("seconds", new int[]{Float.floatToIntBits(seconds)});
        presence.putLongArray("ticks", new long[]{tick});
        return presence;
    }

    @Test
    void presence() throws Exception {
        ListTag players = new ListTag();
        players.add(presence(ALEX, HERE, 12.5F, 3000L));
        players.add(presence(SAM, THERE, 7.25F, 4000L));
        CompoundTag sample = new CompoundTag();
        sample.put("players", players);
        checkRoundTrip("presence", sorted(sample), saved -> sorted(again(Presence.class, saved)));
    }

    @Test
    void storageMarks() throws Exception {
        CompoundTag sample = new CompoundTag();
        sample.putLongArray("marks", new long[]{HERE, THERE, FAR});
        checkRoundTrip("storage_marks", sorted(sample), saved -> sorted(again(StorageMarks.class, saved)));
    }

    private static CompoundTag place(int x, int y, int z, Book.Whose whose) {
        CompoundTag place = new CompoundTag();
        place.putInt("х", x);
        place.putInt("у", y);
        place.putInt("з", z);
        place.putString("чьё", whose.name());
        return place;
    }

    @Test
    void placesBook() throws Exception {
        ListTag places = new ListTag();
        places.add(place(-1200, -40, 3456, Book.Whose.OWN));
        places.add(place(17, 200, -90000, Book.Whose.FOREIGN));
        CompoundTag sample = new CompoundTag();
        sample.put("Места", places);
        checkRoundTrip("places_book", sorted(sample), saved -> {
            Book book = new Book();
            book.load(saved);
            return sorted(WorldSaves.save(book));
        });
    }

    private static CompoundTag chop(long time, long where, String species, int axe) {
        CompoundTag chop = new CompoundTag();
        chop.putLong("когда", time);
        chop.putLong("где", where);
        chop.putString("порода", species);
        chop.putInt("топор", axe);
        return chop;
    }

    @Test
    void choppedTrees() throws Exception {
        ListTag alexSpecies = new ListTag();
        alexSpecies.add(StringTag.valueOf("minecraft:oak_log"));
        alexSpecies.add(StringTag.valueOf("minecraft:birch_log"));
        ListTag samSpecies = new ListTag();
        samSpecies.add(StringTag.valueOf("minecraft:spruce_log"));
        ListTag alexChops = new ListTag();
        alexChops.add(chop(1200L, HERE, "minecraft:oak_log", 1));
        alexChops.add(chop(1100L, THERE, "minecraft:birch_log", 2));
        ListTag samChops = new ListTag();
        samChops.add(chop(1300L, FAR, "minecraft:spruce_log", 3));
        CompoundTag chops = new CompoundTag();
        chops.put(ALEX.toString(), alexChops);
        chops.put(SAM.toString(), samChops);
        CompoundTag series = new CompoundTag();
        series.putLong(ALEX.toString(), 1050L);
        series.putLong(SAM.toString(), 1250L);
        CompoundTag sample = new CompoundTag();
        sample.put(ALEX.toString(), alexSpecies);
        sample.put(SAM.toString(), samSpecies);
        sample.put("рубки", chops);
        sample.put("серии", series);
        checkRoundTrip("chops", sample, saved -> again(Chops.Recall.class, saved));
    }

    private static CompoundTag lostThings(String provider, UUID owner, UUID death, String dimension, long where) {
        CompoundTag target = new CompoundTag();
        target.putString("provider", provider);
        target.putUUID("owner", owner);
        target.putUUID("death", death);
        target.putString("dimension", dimension);
        target.putLong("pos", where);
        return target;
    }

    @Test
    void recovery() throws Exception {
        CompoundTag corpse = lostThings("corpse", ALEX, new UUID(1L, 2L), "minecraft:the_nether", HERE);
        corpse.putUUID("entity", new UUID(5L, 6L));
        ListTag targets = new ListTag();
        targets.add(corpse);
        targets.add(lostThings("gravestone", SAM, new UUID(3L, 4L), "minecraft:overworld", THERE));
        CompoundTag sample = new CompoundTag();
        sample.put("targets", targets);
        Class<? extends SavedData> type = Class.forName("net.donila.friend.module.recovery.RecoveryVersion")
            .asSubclass(SavedData.class);
        checkRoundTrip("recovery", sorted(sample), saved -> sorted(again(type, saved)));
    }
}
