package net.donila.friend.task;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.module.FriendModule;
import net.donila.friend.module.FriendModules;
import net.donila.friend.platform.Platform;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/**
 * Waystones warps (see {@link WaystoneTrip}). Waystones 21.1 fires its teleport events through Balm, which runs on
 * all three loaders, so one subscription through {@code Balm.getEvents().onEvent} serves Fabric, Forge and NeoForge.
 * Balm and Waystones are reached by reflection: the game runs the same without them, and a renamed class or method
 * leaves one warning in the log and the feature off.
 *
 * <p>{@code WaystoneTeleportEvent.Pre} comes before the mod checks the warp (leashed mobs, XP), so Borya is only
 * handed over there; the line and the step aside wait for {@code Post}, which lists who really went.
 *
 * <p>Always on while the mod is loaded, also with the toggle off: Borya himself warped to another world (a warp
 * plate) is refused by cancelling Pre. For another world Waystones does not call {@code changeDimension} but makes a
 * copy of the mob there.
 */
public final class WaystonesTravel implements FriendModule {
    private static final String ID = "waystones";
    private static final String API = "net.blay09.mods.waystones.api.";
    private static final String BALM = "net.blay09.mods.balm.api.";
    // A warp plate retries every few ticks while he stands on it; the log line is written once per 5 s.
    private static final long LOG_EVERY = 100L;
    private static long loggedAt = -LOG_EVERY;

    private static Method preContext;
    private static Method addAdditionalEntity;
    private static Method setCanceled;
    private static Method contextEntity;
    private static Method additionalEntities;
    private static Method targetWaystone;
    private static Method waystoneDimension;
    private static Method waystonePos;
    private static Method waystoneName;
    private static Method postContext;
    private static Method teleported;
    // Handed over in Pre, not yet arrived; keyed by the warp's context, so a warp the mod refused leaves nothing.
    private static final Map<Object, BoryaEntity> HANDED_OVER = new WeakHashMap<>();

    private WaystonesTravel() {
    }

    @Override
    public String id() {
        return ID;
    }

    public static void register() {
        if (!Platform.get().isModLoaded(ID)) return;
        FriendModules.define(ID + ".remarks", "true");
        FriendModules.register(ID, ID, WaystonesTravel::new);
        try {
            Class<?> pre = Class.forName(API + "event.WaystoneTeleportEvent$Pre");
            Class<?> post = Class.forName(API + "event.WaystoneTeleportEvent$Post");
            Class<?> context = Class.forName(API + "WaystoneTeleportContext");
            Class<?> waystone = Class.forName(API + "Waystone");
            preContext = pre.getMethod("getContext");
            addAdditionalEntity = pre.getMethod("addAdditionalEntity", Entity.class);
            setCanceled = pre.getMethod("setCanceled", boolean.class);
            contextEntity = context.getMethod("getEntity");
            additionalEntities = context.getMethod("getAdditionalEntities");
            targetWaystone = context.getMethod("getTargetWaystone");
            waystoneDimension = waystone.getMethod("getDimension");
            waystonePos = waystone.getMethod("getPos");
            waystoneName = waystone.getMethod("getName");
            postContext = post.getMethod("getContext");
            teleported = post.getMethod("getTeleportedEntities");

            Object events = Class.forName(BALM + "Balm").getMethod("getEvents").invoke(null);
            Class<?> priorityType = Class.forName(BALM + "event.EventPriority");
            Object normal = enumConstant(priorityType, "Normal");
            Method onEvent = Class.forName(BALM + "event.BalmEvents").getMethod("onEvent", Class.class, Consumer.class, priorityType);
            onEvent.invoke(events, pre, (Consumer<Object>) WaystonesTravel::before, normal);
            onEvent.invoke(events, post, (Consumer<Object>) WaystonesTravel::after, normal);
            McFriend.LOGGER.info("Waystones teleport events registered through Balm");
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            McFriend.LOGGER.warn("Could not register the Waystones teleport events: {}", error.toString());
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object enumConstant(Class<?> type, String name) {
        return Enum.valueOf((Class) type.asSubclass(Enum.class), name);
    }

    @SuppressWarnings("unchecked")
    private static void before(Object event) {
        try {
            Object context = preContext.invoke(event);
            Entity traveller = (Entity) contextEntity.invoke(context);
            Object waystone = targetWaystone.invoke(context);
            MinecraftServer server = traveller != null ? traveller.getServer() : null;
            if (waystone == null || server == null) return;
            ServerLevel whereTo = server.getLevel((ResourceKey<Level>) waystoneDimension.invoke(waystone));
            if (whereTo == null) return;
            if (traveller instanceof BoryaEntity borya) {
                if (whereTo != borya.level()) {
                    setCanceled.invoke(event, true);
                    logRefusal(borya, whereTo);
                }
                return;
            }
            // Another mod may have added him for another world: there he would arrive as a copy.
            List<?> added = (List<?>) additionalEntities.invoke(context);
            if (added != null && added.removeIf(entity -> entity instanceof BoryaEntity borya && whereTo != borya.level())) {
                logRefusal(null, whereTo);
            }
            if (!(traveller instanceof ServerPlayer you) || !FriendModules.enabled(ID)) return;
            BoryaEntity borya = WaystoneTrip.along(you, whereTo, (BlockPos) waystonePos.invoke(waystone));
            if (borya != null && (added == null || !added.contains(borya))) {
                addAdditionalEntity.invoke(event, borya);
                HANDED_OVER.put(context, borya);
            }
        } catch (ReflectiveOperationException | RuntimeException error) {
            McFriend.LOGGER.debug("Could not read the Waystones teleport event", error);
        }
    }

    private static void after(Object event) {
        try {
            Object context = postContext.invoke(event);
            BoryaEntity borya = HANDED_OVER.remove(context);
            if (borya == null || !(contextEntity.invoke(context) instanceof ServerPlayer you)) return;
            List<?> went = (List<?>) teleported.invoke(event);
            if (went == null || !went.contains(borya)) return;
            Object waystone = targetWaystone.invoke(context);
            String name = waystone != null && waystoneName.invoke(waystone) instanceof Component named ? named.getString() : null;
            WaystoneTrip.arrived(borya, you, name == null || name.isBlank() ? null : name, FriendModules.option(ID + ".remarks", true));
        } catch (ReflectiveOperationException | RuntimeException error) {
            McFriend.LOGGER.debug("Could not read the Waystones teleport event", error);
        }
    }

    private static void logRefusal(BoryaEntity borya, ServerLevel whereTo) {
        long now = whereTo.getGameTime();
        if (now - loggedAt >= LOG_EVERY || now < loggedAt) {
            loggedAt = now;
            McFriend.LOGGER.info("Боря: камнем в {} меня не перенести — в другой мир я ухожу только сам, домой{}",
                whereTo.dimension().location(), borya != null ? "" : " (меня добавили к чужому переносу)");
        }
    }
}
