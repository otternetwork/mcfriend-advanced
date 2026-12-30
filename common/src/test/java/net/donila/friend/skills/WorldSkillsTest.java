package net.donila.friend.skills;

import static net.donila.friend.SavedTags.checkRoundTrip;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.donila.friend.GameBootstrap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class WorldSkillsTest {
    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    private static ListTag strings(String... values) {
        ListTag list = new ListTag();
        for (String value : values) {
            list.add(StringTag.valueOf(value));
        }
        return list;
    }

    private static ListTag numbers(int... values) {
        ListTag list = new ListTag();
        for (int value : values) {
            list.add(IntTag.valueOf(value));
        }
        return list;
    }

    /** Every saved key with its own value, none of them the default. */
    private static CompoundTag fullSave() {
        CompoundTag saved = new CompoundTag();
        saved.put("открытые", strings("borya.шахта", "mine.к1", "fight.м2"));
        saved.putInt("очкиБоя", 2);
        saved.putInt("уровеньБоя", 3);
        saved.putInt("опытБоя", 4);
        saved.put("стенкиПоказаны", numbers(1, 3));
        saved.put("узлыПоказаны", strings("м1", "м2"));
        saved.putInt("ступеньБояПоказана", 5);
        saved.putBoolean("замокБояСломан", true);
        saved.putLong("прожито", 123456789012L);
        saved.putLong("часыБыли", 98765432109L);
        saved.putInt("очкиБориВзято", 6);
        saved.putInt("очкиБориПоказано", 7);
        saved.putInt("ступеньБориПоказана", 8);
        saved.putInt("очкиШахты", 9);
        saved.putInt("уровеньШахты", 4);
        saved.putInt("опытШахты", 11);
        saved.put("стенкиШахтыПоказаны", numbers(2, 4));
        saved.put("узлыШахтыПоказаны", strings("к2"));
        saved.putInt("ступеньШахтыПоказана", 12);
        saved.putBoolean("киркаШахтыПоказана", true);
        saved.putLong("вместеВШахте", 13L);
        saved.put("рудыУчёбы", strings("coal", "iron"));
        saved.putBoolean("первыйУголь", true);
        saved.putBoolean("первоеЖелезо", true);
        saved.putBoolean("первыйЛазурит", true);
        saved.put("первыеРуды", strings("gold"));
        saved.putBoolean("первоеКопаниеЖдёт", true);
        saved.putInt("заработаноСада", 14);
        saved.putInt("buildingPointsEarned", 1);
        saved.putInt("заработаноСтада", 15);
        saved.putInt("ступеньСадаПоказана", 16);
        saved.putInt("ступеньСтадаПоказана", 17);
        saved.putLong("очкоСадаПосле", 18L);
        saved.putLong("очкоСтадаПосле", 19L);
        saved.putBoolean("реакцияСадаОткрыт", true);
        saved.putBoolean("реакцияСтадаОткрыт", true);
        saved.putInt("реакцияСадаСтупень", 20);
        saved.putInt("реакцияСтадаСтупень", 21);
        CompoundTag minimums = new CompoundTag();
        minimums.putInt("food", 22);
        saved.put("supplyMinimums", minimums);
        return saved;
    }

    @Test
    void everythingSavedComesBack() {
        CompoundTag before = fullSave();
        CompoundTag after = SkillSaves.save(SkillSaves.load(before.copy()));
        for (String key : before.getAllKeys()) {
            assertEquals(before.get(key), after.get(key), key);
        }
    }

    /** The same tag goes to clients in the packet SkillSync.Snapshot. */
    @Test
    void keysStayTheSame() throws Exception {
        checkRoundTrip("skills", fullSave(), saved -> SkillSaves.save(SkillSaves.load(saved)));
    }

    @Test
    void valuesLandInTheirFields() {
        WorldSkills skills = SkillSaves.load(fullSave());
        assertEquals(List.of("borya.шахта", "mine.к1", "fight.м2"), skills.opens2);
        assertEquals(List.of(2, 3, 4), List.of(skills.pointsFear, skills.levelNFear, skills.experienceFear));
        assertEquals(List.of(9, 4, 11), List.of(skills.pointsMine, skills.levelNMine, skills.experienceMine));
        assertEquals(List.of(1, 3), skills.wallShow);
        assertEquals(List.of(2, 4), skills.wallMineShow);
        assertEquals(List.of("coal", "iron"), skills.oreLearns);
        assertEquals(List.of(14, 15), List.of(skills.earnedGarden, skills.earnedHerd));
        assertEquals(22, skills.supplyMinimum("food", 5));
    }

    @Test
    void saveWithoutAnyKeysLoadsAsANewWorld() {
        WorldSkills skills = SkillSaves.load(new CompoundTag());
        assertEquals(List.of(), skills.opens2);
        assertEquals(0, skills.levelNMine);
        assertEquals(-1L, skills.livedThrough);
        assertEquals(-1L, skills.clockWas);
        assertNull(skills.wallShow);
        assertNull(skills.nodeMineShow);
        assertNull(skills.tierGardenShow);
        assertEquals(List.of(), skills.oreLearns);
        assertEquals(List.of(), skills.firstOre);
        assertFalse(skills.firstDigWait);
        assertEquals(5, skills.supplyMinimum("food", 5));
    }

    @Test
    void neverShownStaysNeverShownAfterSaving() {
        CompoundTag saved = SkillSaves.save(SkillSaves.load(new CompoundTag()));
        assertFalse(saved.contains("стенкиПоказаны"));
        assertFalse(saved.contains("ступеньШахтыПоказана"));
        assertEquals(saved, SkillSaves.save(SkillSaves.load(saved.copy())));
    }

    @Test
    void oldBuildingSkillsMoveToTheirBranchOnce() {
        CompoundTag old = new CompoundTag();
        old.put("открытые", strings("borya." + BoryaSkills.BUILD_I, "borya." + BoryaSkills.BUILD_II));
        old.putInt("очкиБориВзято", 2);
        WorldSkills skills = SkillSaves.load(old);
        assertEquals(
            List.of(
                "borya." + BoryaSkills.BUILD_UNLOCK,
                "building." + BoryaSkills.BUILD_I,
                "building." + BoryaSkills.BUILD_II
            ),
            skills.opens2
        );
        assertEquals(2, skills.buildingPointsEarned);
        assertEquals(1, skills.pointsBoryaTake);
        CompoundTag moved = SkillSaves.save(skills);
        assertEquals(moved, SkillSaves.save(SkillSaves.load(moved.copy())));
    }

    /** A world that went back to an old version, learned the skill there again and came forward. */
    @Test
    void oldAndNewBuildingSkillsTogetherAreOneSkillAndLoseNoPoint() {
        CompoundTag mixed = new CompoundTag();
        mixed.put("открытые", strings(
            "borya." + BoryaSkills.BUILD_UNLOCK, "building." + BoryaSkills.BUILD_I, "borya." + BoryaSkills.BUILD_I));
        mixed.putInt("buildingPointsEarned", 2);
        mixed.putInt("очкиБориВзято", 2);
        WorldSkills skills = SkillSaves.load(mixed);
        assertEquals(
            List.of("borya." + BoryaSkills.BUILD_UNLOCK, "building." + BoryaSkills.BUILD_I), skills.opens2);
        assertEquals(2, skills.buildingPointsEarned);
        assertEquals(2, skills.pointsBoryaTake);
    }

    @Test
    void buildingPointsAreCappedOnLoad() {
        CompoundTag saved = new CompoundTag();
        saved.putInt("buildingPointsEarned", 50);
        assertEquals(BuildingProgress.MAX_POINTS, SkillSaves.load(saved).buildingPointsEarned);
    }

    @Test
    void supplyMinimumSurvivesSaving() {
        WorldSkills skills = SkillSaves.load(new CompoundTag());
        skills.setSupplyMinimum("wood", 32);
        assertTrue(skills.isDirty());
        assertEquals(32, SkillSaves.load(SkillSaves.save(skills)).supplyMinimum("wood", 5));
    }
}
