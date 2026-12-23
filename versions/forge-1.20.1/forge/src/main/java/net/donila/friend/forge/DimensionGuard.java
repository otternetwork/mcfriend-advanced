package net.donila.friend.forge;

import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;

/**
 * Borya changes worlds only by his own move: home, or through a Nether portal after a player he
 * follows ({@link BoryaEntity#canChangeDimensions()} is true just for these, and
 * {@link BoryaEntity#travelsTo} names the one world the move may take him to).
 *
 * <p>Portals from mods ask {@code canChangeDimensions()} first (Twilight Forest), but some call
 * Forge's two-argument {@code changeDimension(ServerLevel, ITeleporter)} directly (Ars Nouveau warp
 * portals and scrolls, the Iron's Spells portal). That overload does not ask the entity, only fires
 * this event, so the move is cancelled here and the mod gets {@code null} as from any refused move.
 */
final class DimensionGuard {
    // A portal block asks every tick while he stands in it; the log line is written once per 5 s.
    private static final long LOG_EVERY = 100L;
    private static long loggedAt = -LOG_EVERY;

    private DimensionGuard() {
    }

    static void register() {
        MinecraftForge.EVENT_BUS.addListener((EntityTravelToDimensionEvent event) -> {
            if (event.getEntity() instanceof BoryaEntity borya && !borya.travelsTo(event.getDimension())) {
                event.setCanceled(true);
                long now = borya.level().getGameTime();
                if (now - loggedAt >= LOG_EVERY || now < loggedAt) {
                    loggedAt = now;
                    McFriend.LOGGER.info("Боря: в {} меня не перенести — в другой мир я ухожу только сам: домой или за тобой в ад", event.getDimension().location());
                }
            }
        });
    }
}
