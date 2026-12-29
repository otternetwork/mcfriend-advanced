package net.donila.friend.task;

import java.lang.reflect.Method;
import net.donila.friend.McFriend;
import net.donila.friend.platform.Platform;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

/**
 * Mobs a player keeps: tamed animals, Ars Nouveau summons (both {@link OwnableEntity}), Iron's Spells summons and
 * Occultism familiars. Borya keeps a truce with them: they are not his enemies while they leave players alone, and
 * the loader stops them from taking him as a target. The two magic mods are reached by reflection, so the game runs
 * the same without them.
 */
public final class OwnedMobs {
    private static final OwnerGetter IRONS_SUMMON =
        new OwnerGetter("irons_spellbooks", "io.redspace.ironsspellbooks.entity.mobs.IMagicSummon", "getSummoner");
    private static final OwnerGetter OCCULTISM_FAMILIAR =
        new OwnerGetter("occultism", "com.klikli_dev.occultism.common.entity.familiar.IFamiliar", "getFamiliarOwner");

    /**
     * Always friends, whatever they target: MineColonies citizens, visitors and mercenaries, Guard Villagers guards,
     * the Vanilla Backport copper golem. A datapack may add more.
     */
    private static final TagKey<EntityType<?>> FRIENDLY = TagKey.create(Registries.ENTITY_TYPE, McFriend.id("friendly"));

    private OwnedMobs() {
    }

    /** A player's mob that is not attacking a player, or a mob from mcfriend:friendly: Borya neither fears nor fights it. */
    public static boolean truce(Entity entity) {
        return entity instanceof Mob mob
            && (friendly(mob) || byPlayer(mob) && !(Threat.onPrepWhomGen(mob) instanceof Player));
    }

    /** A mob from mcfriend:friendly (colony citizens, guards and their workers). */
    public static boolean friendly(Entity entity) {
        return entity.getType().is(FRIENDLY);
    }

    /**
     * A monster that is nobody's pet. Quark's foxhound is an {@link Enemy} even when a player has tamed it (Quark's
     * shiba is a plain tamable animal); such a pet counts as a friend like a tamed wolf.
     */
    public static boolean hostile(Entity entity) {
        return entity instanceof Enemy && !byPlayer(entity);
    }

    /** True when the mob's owner is a player, online or not. */
    public static boolean byPlayer(Entity entity) {
        if (entity instanceof OwnableEntity ownable) {
            LivingEntity owner = ownable.getOwner();
            if (owner != null) {
                return owner instanceof Player;
            }
            // The owner is offline: only players tame animals, so a tame one is still a player's.
            if (entity instanceof TamableAnimal tamable && tamable.isTame()) {
                return true;
            }
        }
        return IRONS_SUMMON.owner(entity) instanceof Player || OCCULTISM_FAMILIAR.owner(entity) instanceof Player;
    }

    /** The owner getter of another mod's interface, looked up once; null while that mod is absent. */
    private static final class OwnerGetter {
        private final String modId;
        private final String interfaceName;
        private final String getterName;
        private boolean lookedUp;
        private Class<?> type;
        private Method getter;

        private OwnerGetter(String modId, String interfaceName, String getterName) {
            this.modId = modId;
            this.interfaceName = interfaceName;
            this.getterName = getterName;
        }

        private Object owner(Entity entity) {
            if (!this.lookedUp) {
                this.lookedUp = true;
                this.lookUp();
            }
            Class<?> ownedType = this.type;
            Method ownerGetter = this.getter;
            if (ownedType == null || ownerGetter == null || !ownedType.isInstance(entity)) {
                return null;
            }
            try {
                return ownerGetter.invoke(entity);
            } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                this.getter = null;
                McFriend.LOGGER.warn("{}: owner of mobs is unknown from now on", this.modId, error);
                return null;
            }
        }

        private void lookUp() {
            if (!Platform.get().isModLoaded(this.modId)) {
                return;
            }
            try {
                this.type = Class.forName(this.interfaceName);
                this.getter = this.type.getMethod(this.getterName);
            } catch (ReflectiveOperationException | LinkageError error) {
                McFriend.LOGGER.warn("{}: {}.{} not found, its mobs count as wild", this.modId, this.interfaceName,
                    this.getterName, error);
            }
        }
    }
}
