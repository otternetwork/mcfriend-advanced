package net.donila.friend.task;

import static net.donila.friend.SavedTags.assertSame;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import net.donila.friend.GameBootstrap;
import net.donila.friend.diary.DiaryBook;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The stored saves of the 1.20.1 tree loaded on 1.21.1: they become the stored saves of 1.21.1. Only read here. */
class OldSavesTest {
    private static final Path NEW_SAVES = Path.of(System.getProperty("mcfriend.storedFiles"), "saves");
    /** From loaders/neoforge-1.21.1/src/test/stored to the root of the repository. */
    private static final Path OLD_SAVES = Path.of(System.getProperty("mcfriend.storedFiles"))
        .resolve("../../../../../versions/forge-1.20.1/forge/src/test/stored/saves").normalize();
    private static final String DIARY = "mcfriendDiaryBook";

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    private static CompoundTag stored(Path folder, String name) throws Exception {
        return TagParser.parseTag(Files.readString(folder.resolve(name + ".txt")));
    }

    private static CompoundTag rescueAgain(CompoundTag saved) {
        Rescue rescue = new Rescue();
        ItemSaves.load(rescue, saved);
        return ItemSaves.save(rescue);
    }

    private static CompoundTag toolsAgain(CompoundTag saved) {
        Tools tools = new Tools();
        tools.readIt(saved);
        ItemSaves.unpack(tools);
        CompoundTag again = new CompoundTag();
        tools.saved(again);
        return again;
    }

    private static CompoundTag diaryAgain(CompoundTag saved) {
        DiaryBook diary = new DiaryBook();
        ItemSaves.load(diary, saved);
        return ItemSaves.save(diary);
    }

    private static ListTag gifts(CompoundTag tools) {
        return tools.getCompound("Инструменты").getList("Некуда", Tag.TAG_COMPOUND);
    }

    @Test
    void thingsOfTheDead() throws Exception {
        CompoundTag expected = stored(NEW_SAVES, "things_of_the_dead");
        assertSame(expected, rescueAgain(stored(OLD_SAVES, "things_of_the_dead")));
        assertSame(expected, rescueAgain(expected.copy()));
    }

    /** The axe of a removed mod stays as it was saved on 1.20.1 and the pickaxe after it is still read. */
    @Test
    void toolsToGiveBack() throws Exception {
        CompoundTag old = stored(OLD_SAVES, "tools_to_give_back");
        CompoundTag expected = stored(NEW_SAVES, "tools_to_give_back");
        gifts(expected).set(0, gifts(old).getCompound(0).copy());
        CompoundTag saved = toolsAgain(old.copy());
        assertSame(expected, saved);
        assertSame(expected, toolsAgain(saved));
    }

    @Test
    void diaryBook() throws Exception {
        CompoundTag old = stored(OLD_SAVES, "diary_book");
        CompoundTag saved = diaryAgain(old.copy());
        assertSame(stored(NEW_SAVES, "diary_book").getCompound(DIARY), saved.getCompound(DIARY));
        assertEquals(old.get(DIARY + "Unread"), saved.get(DIARY + "Unread"));
    }
}
