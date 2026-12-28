package net.donila.friend.skills;

import net.minecraft.nbt.CompoundTag;

/** 1.21.1: loading and saving take a registry lookup, which the skills do not use. */
final class SkillSaves {
    private SkillSaves() {
    }

    static WorldSkills load(CompoundTag saved) {
        return WorldSkills.load(saved, null);
    }

    static CompoundTag save(WorldSkills skills) {
        return skills.save(new CompoundTag(), null);
    }
}
