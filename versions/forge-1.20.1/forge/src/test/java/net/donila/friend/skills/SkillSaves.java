package net.donila.friend.skills;

import net.minecraft.nbt.CompoundTag;

/** 1.20.1: loading and saving take only the tag. */
final class SkillSaves {
    private SkillSaves() {
    }

    static WorldSkills load(CompoundTag saved) {
        return WorldSkills.load(saved);
    }

    static CompoundTag save(WorldSkills skills) {
        return skills.save(new CompoundTag());
    }
}
