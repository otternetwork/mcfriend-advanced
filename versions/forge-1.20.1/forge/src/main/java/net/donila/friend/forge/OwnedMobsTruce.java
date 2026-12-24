package net.donila.friend.forge;

import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.task.OwnedMobs;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;

/**
 * A player's pets, summons and familiars leave Borya alone (see {@link OwnedMobs}). Their owner-hurt goals copy
 * whatever the owner hit last, so a single punch or a stray spell on Borya would set them all on him. Mobs from
 * mcfriend:friendly (colony citizens, Guard Villagers guards) don't take him as a target either: a guard copies the
 * target of the hero player and answers Borya's stray arrows.
 */
final class OwnedMobsTruce {
    private OwnedMobsTruce() {
    }

    static void register() {
        MinecraftForge.EVENT_BUS.addListener(OwnedMobsTruce::targetChanged);
        MinecraftForge.EVENT_BUS.addListener(OwnedMobsTruce::attacked);
    }

    /** Covers both {@code Mob.setTarget} and the brain's attack target. */
    private static void targetChanged(LivingChangeTargetEvent event) {
        if (event.getNewTarget() instanceof BoryaEntity
            && (OwnedMobs.byPlayer(event.getEntity()) || OwnedMobs.friendly(event.getEntity()))) {
            event.setCanceled(true);
        }
    }

    /** In case something still set one of them on him: no damage, and it forgets him as a target. */
    private static void attacked(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof BoryaEntity borya) || !(event.getSource().getEntity() instanceof Mob mob)
            || !OwnedMobs.truce(mob)) {
            return;
        }
        event.setCanceled(true);
        if (mob.getTarget() == borya) {
            mob.setTarget(null);
        }
        // getMemory throws for a memory the brain doesn't have, so ask first.
        if (mob.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
            && mob.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) == borya) {
            mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
        }
    }
}
