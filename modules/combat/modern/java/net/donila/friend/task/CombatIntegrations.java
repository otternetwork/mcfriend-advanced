package net.donila.friend.task;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.WeakHashMap;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.module.FriendModules;
import net.donila.friend.move.Terrain;
import net.donila.friend.platform.Platform;
import net.donila.friend.skills.FightProgress;
import net.donila.friend.talk.Remark;
import net.minecraft.core.BlockPos;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

public final class CombatIntegrations {
    private static final String BETTER_COMBAT = "bettercombat";
    private static final String COMBAT_ROLL = "combat_roll";
    /** How far a player reaches without a weapon of the mod (the vanilla attack range). */
    private static final double PLAYER_REACH = 3.0;
    private static final Map<BoryaEntity, Swing> SWINGS = new WeakHashMap<>();
    private static final Map<BoryaEntity, Long> NEXT_DODGE = new WeakHashMap<>();
    private static final Map<BoryaEntity, Long> NEXT_REMARK = new WeakHashMap<>();
    private static Method attributes;
    private static Method attackRange;
    /** Since Better Combat 2.x for 1.21: added to the usual reach. Absent in the 1.20.1 builds. */
    private static Method rangeBonus;
    private static boolean rolls;

    private CombatIntegrations() {}

    public static void register() {
        attributes = null;
        attackRange = null;
        rangeBonus = null;
        FriendModules.define(BETTER_COMBAT, "true");
        FriendModules.define(BETTER_COMBAT + ".avoidSwing", "true");
        FriendModules.define(COMBAT_ROLL, "true");
        FriendModules.define(COMBAT_ROLL + ".reactions", "true");
        FriendModules.define(COMBAT_ROLL + ".dodge", "true");
        if (Platform.get().isModLoaded(BETTER_COMBAT) && FriendModules.option(BETTER_COMBAT, true)) {
            try {
                attributes = Class.forName("net.bettercombat.logic.WeaponRegistry").getMethod("getAttributes", ItemStack.class);
                attackRange = attributes.getReturnType().getMethod("attackRange");
                rangeBonus = optional(attributes.getReturnType(), "rangeBonus");
                Platform.get().events().livingDamaged((target, source, base, dealt, blocked) -> {
                    if (dealt > 0 && source.is(DamageTypes.PLAYER_ATTACK) && source.getEntity() instanceof Player player) {
                        observeSwing(player);
                    }
                });
            } catch (ReflectiveOperationException | LinkageError error) {
                McFriend.LOGGER.warn("Could not register Better Combat weapon data", error);
            }
        }
        rolls = (Platform.get().isModLoaded(COMBAT_ROLL) || Platform.get().isModLoaded("combatroll"))
            && FriendModules.option(COMBAT_ROLL, true);
        if (rolls) registerRoll();
        Platform.get().events().serverStarted(server -> {
            SWINGS.clear();
            NEXT_DODGE.clear();
            NEXT_REMARK.clear();
        });
    }

    private static Method optional(Class<?> type, String name) {
        try {
            return type.getMethod(name);
        } catch (NoSuchMethodException absent) {
            return null;
        }
    }

    public static double reach(BoryaEntity who, double fallback) {
        double range = weaponReach(who.getMainHandItem(), fallback);
        return range > 0 ? range : fallback;
    }

    /** Reach with this item for someone who reaches usual blocks without it; 0 if it is not a weapon of the mod. */
    private static double weaponReach(ItemStack stack, double usual) {
        if (attributes == null || attackRange == null || stack.isEmpty()) return 0;
        try {
            Object weapon = attributes.invoke(null, stack);
            if (weapon == null) return 0;
            double absolute = ((Number) attackRange.invoke(weapon)).doubleValue();
            double bonus = rangeBonus == null ? Double.NaN : ((Number) rangeBonus.invoke(weapon)).doubleValue();
            return weaponReach(absolute, bonus, usual);
        } catch (ReflectiveOperationException | LinkageError error) {
            McFriend.LOGGER.warn("Could not read Better Combat weapon range", error);
            attributes = null;
            return 0;
        }
    }

    /** The same rule as the mod's own: an absolute range wins, otherwise the bonus (NaN if there is none) is added. */
    static double weaponReach(double absolute, double bonus, double usual) {
        double range = absolute != 0 ? absolute : usual + bonus;
        return Double.isFinite(range) && range > 0 ? Math.min(7.0, range) : 0;
    }

    private static void observeSwing(Player player) {
        if (!FriendModules.option(BETTER_COMBAT + ".avoidSwing", true) || player.level().isClientSide) return;
        double range = weaponReach(player.getMainHandItem(), PLAYER_REACH);
        if (range == 0) return;
        Vec3 look = player.getLookAngle();
        Vec3 facing = new Vec3(look.x, 0, look.z).normalize();
        long until = player.level().getGameTime() + 8;
        for (BoryaEntity who : player.level().getEntitiesOfClass(BoryaEntity.class, player.getBoundingBox().inflate(range))) {
            Vec3 offset = who.position().subtract(player.position());
            Vec3 horizontal = new Vec3(offset.x, 0, offset.z);
            if (offset.lengthSqr() <= range * range && facing.dot(horizontal.normalize()) >= 0.6 && who.hasLineOfSight(player)) {
                SWINGS.put(who, new Swing(player, until));
            }
        }
    }

    public static boolean avoidSwing(BoryaEntity who) {
        Swing swing = SWINGS.get(who);
        if (swing == null || swing.player.level() != who.level() || who.level().getGameTime() >= swing.until) return false;
        return Fear.stepBack(who, swing.player);
    }

    public static boolean dodge(BoryaEntity who, Mob enemy) {
        if (!rolls || !FriendModules.option(COMBAT_ROLL + ".dodge", true) || FightProgress.levelN() < 9
                || !who.onGround() || who.isInWater() || who.isPassenger() || who.isUsingItem()) return false;
        long now = who.level().getGameTime();
        if (now < NEXT_DODGE.getOrDefault(who, 0L)) return false;
        boolean threat = enemy instanceof Creeper ? Enemies.hisses(enemy) && enemy.distanceTo(who) < 4
            : enemy.getTarget() == who && (enemy instanceof Zombie && enemy.swinging && enemy.distanceTo(who) < 3
                || Enemies.arrow2(enemy) && enemy.isUsingItem() && enemy.getTicksUsingItem() >= 12);
        if (!threat || !who.hasLineOfSight(enemy)) return false;
        Vec3 away = who.position().subtract(enemy.position());
        Vec3 side = new Vec3(-away.z, 0, away.x).normalize().scale(1.25);
        if (side.lengthSqr() < 0.1) return false;
        if (!safeDodge(who, side)) {
            side = side.scale(-1);
            if (!safeDodge(who, side)) return false;
        }
        who.stop();
        who.setDeltaMovement(side.scale(0.55));
        who.hurtMarked = true;
        NEXT_DODGE.put(who, now + 100);
        return true;
    }

    private static boolean safeDodge(BoryaEntity who, Vec3 offset) {
        BlockPos landing = BlockPos.containing(who.position().add(offset));
        return who.level().hasChunkAt(landing) && Terrain.standable(who.level(), landing, who.getBbHeight())
            && !Terrain.painStands(who.level(), landing) && !Terrain.wet(who.level(), landing)
            && who.level().noCollision(who, who.getBoundingBox().expandTowards(offset));
    }

    private static void registerRoll() {
        try {
            Class<?> events;
            try {
                events = Class.forName("net.combat_roll.api.event.ServerSideRollEvents");
            } catch (ClassNotFoundException legacy) {
                events = Class.forName("net.combatroll.api.event.ServerSideRollEvents");
            }
            Class<?> listener = Class.forName(events.getName() + "$PlayerStartRolling");
            Method callback = listener.getMethod("onPlayerStartedRolling", net.minecraft.server.level.ServerPlayer.class, Vec3.class);
            var field = events.getField("PLAYER_START_ROLLING");
            Object proxy = Proxy.newProxyInstance(listener.getClassLoader(), new Class<?>[]{listener}, (object, method, args) -> {
                if (method.equals(callback)) {
                    reactToRoll((Player) args[0]);
                    return null;
                }
                return switch (method.getName()) {
                    case "equals" -> object == args[0];
                    case "hashCode" -> System.identityHashCode(object);
                    case "toString" -> "McFriend roll listener";
                    default -> throw new UnsupportedOperationException(method.getName());
                };
            });
            field.getType().getMethod("register", Object.class).invoke(field.get(null), proxy);
        } catch (ReflectiveOperationException | LinkageError error) {
            McFriend.LOGGER.warn("Could not register Combat Roll player reactions", error);
        }
    }

    private static void reactToRoll(Player player) {
        if (!FriendModules.option(COMBAT_ROLL + ".reactions", true) || player.level().isClientSide) return;
        long now = player.level().getGameTime();
        for (BoryaEntity who : player.level().getEntitiesOfClass(BoryaEntity.class, player.getBoundingBox().inflate(8))) {
            if (who.distanceToSqr(player) > 64 || !who.isAlive() || who.perished() || who.isSleeping() || who.inFaint()
                    || who.bubble().say() || !who.hasLineOfSight(player) || now < NEXT_REMARK.getOrDefault(who, 0L)) continue;
            if (Remark.say2(who, McFriend.id("combat_roll_notice"), null)) NEXT_REMARK.put(who, now + 160);
        }
    }

    private record Swing(Player player, long until) {}
}
