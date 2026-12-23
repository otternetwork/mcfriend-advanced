package net.donila.friend.entity;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;

/**
 * Blood Magic's sacrifice damage: the Well of Suffering ritual ({@code bloodmagic:ritual}), the Dagger of Sacrifice
 * and the corrosive Regeneration ritual ({@code bloodmagic:sacrifice}). Without a source entity it went straight
 * through and knocked Borya out, again after every revival. Matched by id, so the game needs no Blood Magic.
 */
public final class BloodMagicDamage {
    private static final ResourceKey<DamageType> RITUAL =
        ResourceKey.create(Registries.DAMAGE_TYPE, new ResourceLocation("bloodmagic", "ritual"));
    private static final ResourceKey<DamageType> SACRIFICE =
        ResourceKey.create(Registries.DAMAGE_TYPE, new ResourceLocation("bloodmagic", "sacrifice"));

    private BloodMagicDamage() {
    }

    public static boolean sacrifice(DamageSource source) {
        return source.is(RITUAL) || source.is(SACRIFICE);
    }
}
