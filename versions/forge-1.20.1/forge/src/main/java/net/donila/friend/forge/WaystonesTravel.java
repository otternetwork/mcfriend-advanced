package net.donila.friend.forge;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.module.FriendModule;
import net.donila.friend.module.FriendModules;
import net.donila.friend.task.WaystoneTrip;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.ModList;

/**
 * Waystones warps (see {@link WaystoneTrip}). Its teleport events are Balm events, and Balm on Forge posts every one
 * of them on the Forge bus as well, so they are heard here by class name and read by reflection: the game runs the
 * same without the mod.
 *
 * <p>{@code WaystoneTeleportEvent.Pre} comes before the mod checks the warp (warp mode, XP, dimension), so Borya
 * is only handed over there; the line and the step aside wait for {@code Post}, which lists who really went.
 * Listening at the lowest priority, after anything that changes the destination. Pre is not cancelable on Forge.
 *
 * <p>Always on while the mod is loaded, also with the toggle off: Borya himself on a warp plate to another world is
 * refused. For another world Waystones does not call {@code changeDimension} but makes a copy of the mob there,
 * past {@link DimensionGuard}.
 */
final class WaystonesTravel implements FriendModule {
    private static final String ID = "waystones";
    private static final String API = "net.blay09.mods.waystones.api.";
    // A warp plate retries every few ticks while he stands on it; the log line is written once per 5 s.
    private static final long LOG_EVERY = 100L;
    private static long loggedAt = -LOG_EVERY;

    private static Method preContext;
    private static Method preDestination;
    private static Method addAdditionalEntity;
    private static Method setDimensionalResult;
    private static Object deny;
    private static Method contextEntity;
    private static Method additionalEntities;
    private static Method targetWaystone;
    private static Method destinationLevel;
    private static Method destinationLocation;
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

    static void register() {
        if (!ModList.get().isLoaded(ID)) return;
        FriendModules.define(ID + ".remarks", "true");
        FriendModules.register(ID, ID, WaystonesTravel::new);
        try {
            Class<?> pre = Class.forName(API + "WaystoneTeleportEvent$Pre");
            Class<?> post = Class.forName(API + "WaystoneTeleportEvent$Post");
            Class<?> context = Class.forName(API + "IWaystoneTeleportContext");
            Class<?> destination = Class.forName(API + "TeleportDestination");
            Class<?> result = Class.forName(API + "EventResult");
            preContext = pre.getMethod("getContext");
            preDestination = pre.getMethod("getDestination");
            addAdditionalEntity = pre.getMethod("addAdditionalEntity", Entity.class);
            setDimensionalResult = pre.getMethod("setDimensionalTeleportResult", result);
            deny = result.getField("DENY").get(null);
            contextEntity = context.getMethod("getEntity");
            additionalEntities = context.getMethod("getAdditionalEntities");
            targetWaystone = context.getMethod("getTargetWaystone");
            destinationLevel = destination.getMethod("getLevel");
            destinationLocation = destination.getMethod("getLocation");
            waystoneName = Class.forName(API + "IWaystone").getMethod("getName");
            postContext = post.getMethod("getContext");
            teleported = post.getMethod("getTeleportedEntities");
            listen(pre.asSubclass(Event.class), WaystonesTravel::before);
            listen(post.asSubclass(Event.class), WaystonesTravel::after);
        } catch (ReflectiveOperationException | LinkageError | ClassCastException error) {
            McFriend.LOGGER.warn("Could not register the Waystones teleport events", error);
        }
    }

    private static <T extends Event> void listen(Class<T> type, Consumer<Event> handler) {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, type, handler::accept);
    }

    private static void before(Event event) {
        try {
            Object context = preContext.invoke(event);
            Object destination = preDestination.invoke(event);
            if (destination == null || !(destinationLevel.invoke(destination) instanceof ServerLevel whereTo)) return;
            Entity traveller = (Entity) contextEntity.invoke(context);
            if (traveller instanceof BoryaEntity borya) {
                if (whereTo != borya.level()) {
                    setDimensionalResult.invoke(event, deny);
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
            BoryaEntity borya = WaystoneTrip.along(you, whereTo, BlockPos.containing((Vec3) destinationLocation.invoke(destination)));
            if (borya != null && (added == null || !added.contains(borya))) {
                addAdditionalEntity.invoke(event, borya);
                HANDED_OVER.put(context, borya);
            }
        } catch (ReflectiveOperationException | RuntimeException error) {
            McFriend.LOGGER.debug("Could not read the Waystones teleport event", error);
        }
    }

    private static void after(Event event) {
        try {
            Object context = postContext.invoke(event);
            BoryaEntity borya = HANDED_OVER.remove(context);
            if (borya == null || !(contextEntity.invoke(context) instanceof ServerPlayer you)) return;
            List<?> went = (List<?>) teleported.invoke(event);
            if (went == null || !went.contains(borya)) return;
            Object waystone = targetWaystone.invoke(context);
            String name = waystone != null ? (String) waystoneName.invoke(waystone) : null;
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
