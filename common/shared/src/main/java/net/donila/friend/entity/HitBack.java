package net.donila.friend.entity;

import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Borya hits back a player who keeps waking him: a mob's hit, but equally strong on every difficulty and with its own
 * death message. Not a damage type of our own in data/: one such file makes 1.21.1 call the whole world experimental
 * and warn the player when he opens it.
 */
final class HitBack extends DamageSource {
    /** @param mobHit the vanilla type {@code mob_attack} */
    HitBack(Holder<DamageType> mobHit, Entity borya) {
        super(mobHit, borya);
    }

    @Override
    public boolean scalesWithDifficulty() {
        return false;
    }

    @Override
    public Component getLocalizedDeathMessage(LivingEntity victim) {
        return Component.translatable(
            "death.attack.mcfriend.borya_hit", victim.getDisplayName(), this.getEntity().getDisplayName()
        );
    }
}
