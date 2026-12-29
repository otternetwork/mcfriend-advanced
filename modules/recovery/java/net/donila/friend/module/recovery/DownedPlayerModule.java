package net.donila.friend.module.recovery;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.module.FriendModule;
import net.donila.friend.module.FriendModules;
import net.donila.friend.platform.Platform;
import net.donila.friend.skills.BoryaSkills;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * First aid for a player a revive mod knocked down instead of killing: Borya runs to them, calls for help when enemies
 * are near and revives them through the mod, or guards them while the others are called. The adapter of each mod knows what "down", "helped" and "revive" mean.
 */
abstract class DownedPlayerModule implements FriendModule {
    private static final List<DownedPlayerModule> adapters = new ArrayList<>();

    private final Map<BoryaEntity, Companion> companions = new WeakHashMap<>();
    private final Map<UUID, Attempt> attempts = new HashMap<>();
    private boolean ready;

    @Override
    public final void init() {
        try {
            bind();
            ready = true;
            adapters.add(this);
            Platform.get().events().serverStopped(serverStopped -> {
                companions.clear();
                attempts.clear();
            });
            Platform.get().events().playerDisconnect((player, game) -> attempts.remove(player.getUUID()));
        } catch (ReflectiveOperationException | LinkageError failure) {
            disable(failure);
        }
    }

    /** Finds the mod's classes and methods; throws when this version of the mod has none of them. */
    abstract void bind() throws ReflectiveOperationException;

    /** Name of the mod for the log. */
    abstract String title();

    abstract boolean down(ServerPlayer player) throws ReflectiveOperationException;

    /** Another player is reviving them already, or they revive themselves. */
    abstract boolean helped(ServerPlayer player) throws ReflectiveOperationException;

    /** Ticks Borya kneels next to the player before reviving. */
    abstract int duration() throws ReflectiveOperationException;

    /** Blocks from the player within which Borya kneels. */
    abstract double reach() throws ReflectiveOperationException;

    abstract void revive(ServerPlayer player) throws ReflectiveOperationException;

    /** False: Borya only stands guard next to the player and calls the others for help. */
    boolean revives() {
        return true;
    }

    private boolean ready() {
        return ready && FriendModules.option(id() + ".assist", true);
    }

    static boolean available() {
        for (DownedPlayerModule adapter : adapters) {
            if (adapter.ready()) return true;
        }
        return false;
    }

    static boolean available(String id) {
        for (DownedPlayerModule adapter : adapters) {
            if (adapter.id().equals(id) && adapter.ready()) return true;
        }
        return false;
    }

    static boolean downed(Player player) {
        if (!(player instanceof ServerPlayer downed)) return false;
        for (DownedPlayerModule adapter : adapters) {
            if (!adapter.ready) continue;
            try {
                if (adapter.down(downed)) return true;
            } catch (ReflectiveOperationException | RuntimeException failure) {
                adapter.disable(failure);
            }
        }
        return false;
    }

    static UUID helped(BoryaEntity borya) {
        for (DownedPlayerModule adapter : adapters) {
            if (adapter.walkTo(borya) != null) return adapter.companions.get(borya).player();
        }
        return null;
    }

    static BlockPos destination(BoryaEntity borya) {
        for (DownedPlayerModule adapter : adapters) {
            BlockPos pos = adapter.walkTo(borya);
            if (pos != null) return pos;
        }
        return null;
    }

    private BlockPos walkTo(BoryaEntity borya) {
        if (!ready() || !(borya.level() instanceof ServerLevel level)) return null;
        Companion companion = companions.get(borya);
        if (companion == null) return null;
        Attempt attempt = attempts.get(companion.player());
        if (attempt == null || !attempt.borya.equals(borya.getUUID())
                || !(level.getPlayerByUUID(companion.player()) instanceof ServerPlayer player)) return null;
        if (attempt.walk) return player.blockPosition();
        return attempt.startedAt >= 0 ? borya.blockPosition() : null;
    }

    @Override
    public void tick(BoryaEntity borya) {
        if (!ready() || !BoryaSkills.learned(BoryaSkills.FIRST_AID)
                || !(borya.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (borya.tasks().boatCompanion() instanceof ServerPlayer followed) {
            companions.put(borya, new Companion(followed.getUUID(), now));
        }
        Companion companion = companions.get(borya);
        if (companion == null) return;
        UUID id = companion.player();
        Attempt attempt = attempts.get(id);
        if (!(level.getPlayerByUUID(id) instanceof ServerPlayer player) || player.isSpectator()) {
            if (attempt != null && attempt.borya.equals(borya.getUUID())) attempts.remove(id);
            companions.remove(borya);
            return;
        }
        if (attempt != null && !attempt.borya.equals(borya.getUUID()) && now - attempt.lastSeen < 20) return;
        if (attempt == null && (now - companion.at() > 200 || borya.distanceToSqr(player) > 24 * 24)) return;
        try {
            if (player.isDeadOrDying() || !down(player)) {
                attempts.remove(id);
                if (attempt != null && player.isDeadOrDying()) {
                    RecoveryModule.say(player, id(), "revive_failed");
                    RecoveryModule.note(borya, player, id(), "revive_failed");
                }
                return;
            }
            if (attempt == null || !attempt.borya.equals(borya.getUUID())) {
                attempt = new Attempt(borya.getUUID());
                attempts.put(id, attempt);
                RecoveryModule.say(player, id(), "revive_hold");
            }
            attempt.lastSeen = now;
            boolean threat = RecoveryModule.danger(borya, player.blockPosition());
            boolean human = helped(player);
            boolean able = RecoveryModule.able(borya) && borya.distanceToSqr(player) <= 24 * 24;
            double distance = borya.distanceToSqr(player);
            double reach = reach();
            attempt.walk = !attempt.finished && !human && !threat && able
                && (distance > reach * reach || !borya.hasLineOfSight(player));
            if (threat && now >= attempt.callsAgain) {
                for (ServerPlayer nearby : level.players()) {
                    if (!nearby.isSpectator() && nearby.distanceToSqr(player) <= 24 * 24) {
                        RecoveryModule.say(nearby, id(), "revive_call");
                    }
                }
                attempt.callsAgain = now + 100;
            }
            if (attempt.finished || human || threat || !able || attempt.walk) {
                attempt.startedAt = -1;
                return;
            }
            if (attempt.startedAt < 0) {
                attempt.startedAt = now;
                RecoveryModule.say(player, id(), revives() ? "revive_start" : "revive_guard");
                return;
            }
            if (!revives()) {
                if (now >= attempt.callsAgain) {
                    for (ServerPlayer nearby : level.players()) {
                        if (nearby != player && !nearby.isSpectator() && nearby.distanceToSqr(player) <= 64 * 64) {
                            RecoveryModule.say(nearby, id(), "revive_call");
                        }
                    }
                    attempt.callsAgain = now + 200;
                }
                return;
            }
            if (now - attempt.startedAt < duration()) return;
            attempt.finished = true;
            if (borya.getRandom().nextInt(100) < FriendModules.integer(id() + ".successChance", 0, 100)) {
                revive(player);
                if (!down(player)) {
                    RecoveryModule.note(borya, player, id(), "revive_done");
                    RecoveryModule.say(player, id(), "revive_done");
                    attempts.remove(id);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException failure) {
            disable(failure);
        }
    }

    private void disable(Throwable failure) {
        ready = false;
        companions.clear();
        attempts.clear();
        McFriend.LOGGER.warn("{} integration is unavailable", title(), failure);
    }

    private record Companion(UUID player, long at) {}

    private static final class Attempt {
        final UUID borya;
        long lastSeen;
        long startedAt = -1;
        long callsAgain;
        boolean walk;
        boolean finished;

        Attempt(UUID borya) {
            this.borya = borya;
        }
    }
}
