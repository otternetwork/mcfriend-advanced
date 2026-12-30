package net.donila.friend.skills;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class BuildingProgress {
    public static final String BRANCH = "building";
    public static final int MAX_POINTS = 2;

    private BuildingProgress() {
    }

    static boolean upgrade(String id) {
        return BoryaSkills.BUILD_I.equals(id) || BoryaSkills.BUILD_II.equals(id);
    }

    public static boolean learned(String id) {
        return OpenSkills.opens(BRANCH, id);
    }

    public static int earned() {
        return WorldSkills.get().buildingPointsEarned;
    }

    public static int points() {
        return Math.max(0, earned() - OpenSkills.opensInBranch(BRANCH));
    }

    /** Очко строительства есть и его есть на что потратить: счётчик навыков в колесе и напоминание Бори. */
    public static boolean existsOnPrepWhatSpend() {
        return points() > 0 && (reachable(BoryaSkills.BUILD_I) || reachable(BoryaSkills.BUILD_II));
    }

    static boolean reachable(String id) {
        return upgrade(id) && BoryaSkills.learned(BoryaSkills.BUILD_UNLOCK) && !learned(id)
            && (BoryaSkills.BUILD_I.equals(id) || learned(BoryaSkills.BUILD_I));
    }

    static synchronized boolean buy(String id) {
        if (points() == 0 || !reachable(id)) {
            return false;
        }
        OpenSkills.opens2(BRANCH, id);
        return true;
    }

    public static synchronized boolean completedProject() {
        WorldSkills skills = WorldSkills.get();
        if (!BoryaSkills.learned(BoryaSkills.BUILD_UNLOCK) || skills.buildingPointsEarned >= MAX_POINTS) {
            return false;
        }
        skills.buildingPointsEarned++;
        skills.changed();
        return true;
    }

    static void migrate(WorldSkills skills) {
        // Старые и новые имена бывают в одном мире (открывали старой версией): навык всё равно один и стоит одно очко.
        Set<String> unlocked = new LinkedHashSet<>(skills.opens2);
        boolean fence = unlocked.remove(OpenSkills.BORYA + "." + BoryaSkills.BUILD_I);
        boolean wall = unlocked.remove(OpenSkills.BORYA + "." + BoryaSkills.BUILD_II);
        if (!fence && !wall) {
            return;
        }
        unlocked.add(OpenSkills.BORYA + "." + BoryaSkills.BUILD_UNLOCK);
        unlocked.add(BRANCH + "." + BoryaSkills.BUILD_I);
        if (wall) {
            unlocked.add(BRANCH + "." + BoryaSkills.BUILD_II);
        }
        skills.opens2 = List.copyOf(unlocked);
        skills.buildingPointsEarned = Math.max(skills.buildingPointsEarned, wall ? 2 : 1);
        if (fence && wall) {
            skills.pointsBoryaTake = Math.max(0, skills.pointsBoryaTake - 1);
        }
    }
}
