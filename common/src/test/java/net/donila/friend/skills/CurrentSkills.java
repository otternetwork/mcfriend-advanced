package net.donila.friend.skills;

/** Lets tests of other packages start from a new world's skills. */
public final class CurrentSkills {
    private CurrentSkills() {
    }

    public static void newWorld() {
        WorldSkills.resetClient();
    }
}
