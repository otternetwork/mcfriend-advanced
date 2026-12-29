package net.donila.friend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.Arrays;
import java.util.Comparator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.SnbtPrinterTagVisitor;
import net.minecraft.nbt.Tag;

/** Compares saved NBT with what was loaded and with the stored files in src/test/stored/saves. */
public final class SavedTags {
    private SavedTags() {
    }

    /** Loads the tag into a new object and saves that object. */
    @FunctionalInterface
    public interface LoadAndSave {
        CompoundTag again(CompoundTag saved) throws Exception;
    }

    /** NBT as text with sorted keys, one per line. */
    private static String text(CompoundTag tag) {
        return new SnbtPrinterTagVisitor().visit(tag) + "\n";
    }

    public static void assertSame(CompoundTag expected, CompoundTag actual) {
        assertEquals(text(expected), text(actual));
    }

    public static void checkStored(String name, CompoundTag saved) throws IOException {
        StoredFiles.check("saves/" + name + ".txt", text(saved));
    }

    /** The sample comes back whole from loading and saving, and has the form of the stored file. */
    public static void checkRoundTrip(String name, CompoundTag sample, LoadAndSave loadAndSave) throws Exception {
        CompoundTag saved = loadAndSave.again(sample.copy());
        assertSame(sample, saved);
        checkStored(name, saved);
    }

    /**
     * Each flag alone is on in turn, so two swapped flags show. A flag inside other compounds is named by its path:
     * "outer/inner/flag".
     */
    public static void checkFlags(CompoundTag sample, LoadAndSave loadAndSave, String... flags) throws Exception {
        for (String flagThatIsOn : flags) {
            CompoundTag oneFlag = sample.copy();
            for (String flag : flags) {
                setFlag(oneFlag, flag, flag.equals(flagThatIsOn));
            }

            assertSame(oneFlag, loadAndSave.again(oneFlag.copy()));
        }
    }

    private static void setFlag(CompoundTag tag, String path, boolean value) {
        String[] names = path.split("/");
        CompoundTag owner = tag;
        for (int i = 0; i < names.length - 1; i++) {
            assertTrue(owner.contains(names[i]), "not in the sample: " + path);
            owner = owner.getCompound(names[i]);
        }

        String flag = names[names.length - 1];
        assertTrue(owner.contains(flag), "not in the sample: " + path);
        owner.putBoolean(flag, value);
    }

    /** For data kept in sets and maps: their order in lists and long arrays means nothing and may change. */
    public static CompoundTag sorted(CompoundTag tag) {
        CompoundTag sorted = new CompoundTag();
        for (String key : tag.getAllKeys()) {
            sorted.put(key, sortedTag(tag.get(key)));
        }

        return sorted;
    }

    private static Tag sortedTag(Tag tag) {
        if (tag instanceof CompoundTag compound) {
            return sorted(compound);
        }

        if (tag instanceof LongArrayTag numbers) {
            long[] values = numbers.getAsLongArray().clone();
            Arrays.sort(values);
            return new LongArrayTag(values);
        }

        if (tag instanceof ListTag list) {
            ListTag sorted = new ListTag();
            list.stream().map(SavedTags::sortedTag).sorted(Comparator.comparing(Tag::toString)).forEach(sorted::add);
            return sorted;
        }

        return tag;
    }
}
