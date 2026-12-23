package net.donila.friend.forge;

import java.lang.reflect.Method;
import java.util.List;
import java.util.function.Consumer;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.ModList;

/**
 * Waystones warps. Its teleport events are Balm events, and Balm on Forge posts every one of them on the Forge bus
 * as well, so they are heard here by class name and read by reflection: the game runs the same without the mod.
 * Listening at the lowest priority, after anything that changes the destination. Pre is not cancelable on Forge.
 *
 * <p>Borya himself on a warp plate to another world is refused. For another world Waystones does not call
 * {@code changeDimension} but makes a copy of the mob there, past {@link DimensionGuard}.
 */
final class WaystonesTravel {
    private static final String ID = "waystones";
    private static final String API = "net.blay09.mods.waystones.api.";
    // A warp plate retries every few ticks while he stands on it; the log line is written once per 5 s.
    private static final long LOG_EVERY = 100L;
    private static long loggedAt = -LOG_EVERY;

    private static Method preContext;
    private static Method preDestination;
    private static Method setDimensionalResult;
    private static Object deny;
    private static Method contextEntity;
    private static Method additionalEntities;
    private static Method destinationLevel;

    private WaystonesTravel() {
    }

    static void register() {
        if (!ModList.get().isLoaded(ID)) return;
        try {
            Class<?> pre = Class.forName(API + "WaystoneTeleportEvent$Pre");
            Class<?> context = Class.forName(API + "IWaystoneTeleportContext");
            Class<?> destination = Class.forName(API + "TeleportDestination");
            Class<?> result = Class.forName(API + "EventResult");
            preContext = pre.getMethod("getContext");
            preDestination = pre.getMethod("getDestination");
            setDimensionalResult = pre.getMethod("setDimensionalTeleportResult", result);
            deny = result.getField("DENY").get(null);
            contextEntity = context.getMethod("getEntity");
            additionalEntities = context.getMethod("getAdditionalEntities");
            destinationLevel = destination.getMethod("getLevel");
            listen(pre.asSubclass(Event.class), WaystonesTravel::before);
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
