package net.donila.friend.skills;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.donila.friend.GameBootstrap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MineProgressTest {
    private static final String LUCK = "удача1";

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    @BeforeEach
    @AfterEach
    void newWorld() {
        WorldSkills.resetClient();
    }

    private static CompoundTag miningSave(boolean pickaxeOpen, int level, int experience, int points) {
        CompoundTag saved = new CompoundTag();
        ListTag open = new ListTag();
        if (pickaxeOpen) {
            open.add(StringTag.valueOf("mine.к1"));
        }
        saved.put("открытые", open);
        saved.putInt("уровеньШахты", level);
        saved.putInt("опытШахты", experience);
        saved.putInt("очкиШахты", points);
        return saved;
    }

    private static void assertMining(WorldSkills skills, int level, int experience, int points) {
        assertEquals(level, skills.levelNMine, "level");
        assertEquals(experience, skills.experienceMine, "experience");
        assertEquals(points, skills.pointsMine, "points");
    }

    private static void play(CompoundTag saved) {
        WorldSkills.substitute(SkillSaves.load(saved));
    }

    @Test
    void openPickaxeAtLevelZeroGetsItsLevelAndPointsOnLoad() {
        // Level 1, then 30 of the 55 buy level 2 with its point; 25 of the next 40 are left.
        assertMining(SkillSaves.load(miningSave(true, 0, 55, 0)), 2, 25, 1);
    }

    @Test
    void openPickaxeWithoutExperienceStartsAtLevelOne() {
        assertMining(SkillSaves.load(miningSave(true, 0, 0, 0)), 1, 0, 0);
    }

    @Test
    void repairKeepsPointsAlreadyThere() {
        assertMining(SkillSaves.load(miningSave(true, 0, 55, 3)), 2, 25, 4);
    }

    @Test
    void worldBeforeThePickaxeLessonStaysAtLevelZero() {
        assertMining(SkillSaves.load(miningSave(false, 0, 55, 0)), 0, 55, 0);
    }

    @Test
    void normalSaveIsUnchanged() {
        assertMining(SkillSaves.load(miningSave(true, 3, 53, 1)), 3, 53, 1);
    }

    @Test
    void repairingTwiceChangesNothing() {
        WorldSkills skills = SkillSaves.load(miningSave(true, 0, 55, 0));
        CompoundTag repairedOnce = SkillSaves.save(skills);
        MineProgress.repair(skills);
        assertEquals(repairedOnce, SkillSaves.save(skills));
        assertEquals(repairedOnce, SkillSaves.save(SkillSaves.load(repairedOnce)));
    }

    @Test
    void allLevelsAtOnceStopAtTheLast() {
        // 1116 is the price of all nine level-ups together.
        assertMining(SkillSaves.load(miningSave(true, 1, 1116 + 77, 0)), MineProgress.LAST, 0, 9);
    }

    @Test
    void experienceRaisesTheLevelExactlyAtItsPrice() {
        play(miningSave(true, 1, 0, 0));
        assertEquals(0, MineProgress.addExperience(29));
        assertMining(WorldSkills.get(), 1, 29, 0);
        assertEquals(2, MineProgress.addExperience(1));
        assertMining(WorldSkills.get(), 2, 0, 1);
        assertEquals(40, MineProgress.needExperience());
    }

    @Test
    void lastLevelTakesNoMoreExperience() {
        play(miningSave(true, MineProgress.LAST, 0, 2));
        assertEquals(0, MineProgress.addExperience(500));
        assertMining(WorldSkills.get(), MineProgress.LAST, 0, 2);
        assertEquals(0, MineProgress.needExperience());
    }

    @Test
    void firstLevelOpensThePickaxeWithoutAPoint() {
        MineProgress.plusLevelN();
        assertTrue(MineProgress.take(MineProgress.PICKAXE));
        assertMining(WorldSkills.get(), 1, 0, 0);
        MineProgress.plusLevelN();
        assertMining(WorldSkills.get(), 2, 0, 1);
    }

    @Test
    void skillCostsOnePointAndIsBoughtOnce() {
        play(miningSave(true, 3, 0, 2));
        assertTrue(MineProgress.take2(LUCK));
        assertTrue(MineProgress.take(LUCK));
        assertEquals(1, MineProgress.points());
        assertFalse(MineProgress.take2(LUCK));
        assertEquals(1, MineProgress.points());
    }

    @Test
    void skillIsNotSoldWithoutPoints() {
        play(miningSave(true, 1, 0, 0));
        assertFalse(MineProgress.take2(LUCK));
        assertFalse(MineProgress.take(LUCK));
    }
}
