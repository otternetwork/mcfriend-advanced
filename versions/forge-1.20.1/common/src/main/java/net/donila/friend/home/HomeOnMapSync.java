package net.donila.friend.home;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.ModEntities;
import net.donila.friend.platform.Network;
import net.donila.friend.platform.Platform;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Tells every player where Borya's home is, so the client can mark it on JourneyMap ({@code client/JourneyMapHome}).
 * Once a second, and only when it changed for that player: on joining, a new or moved home, no home any more.
 * Only the primary home in the overworld counts; a camp is not marked. Only 1.20.1.
 */
public final class HomeOnMapSync {
    private static final int EVERY = 20;
    private static final Map<UUID, HomeOnMap> SENT_OFF = new HashMap<>();

    private HomeOnMapSync() {
    }

    public static void register() {
        Platform.get().network().s2c(new Network.Type<>(HomeOnMap.class, HomeOnMap.ID, HomeOnMap::read));
        Platform.get().events().serverTickEnd(HomeOnMapSync::tick);
        Platform.get().events().playerDisconnect((player, server) -> SENT_OFF.remove(player.getUUID()));
        Platform.get().events().serverStopped(server -> SENT_OFF.clear());
    }

    private static void tick(MinecraftServer server) {
        if (server.getTickCount() % EVERY != 0) {
            return;
        }
        HomeOnMap home = home(server.overworld());
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!home.equals(SENT_OFF.get(player.getUUID())) && Platform.get().canSend(player, HomeOnMap.ID)) {
                Platform.get().sendToPlayer(player, home);
                SENT_OFF.put(player.getUUID(), home);
            }
        }
    }

    private static HomeOnMap home(ServerLevel overworld) {
        return overworld.getEntities(ModEntities.BORYA, borya -> borya.isAlive() && borya.home().primaryHome() != null)
            .stream()
            .min(Comparator.comparing(BoryaEntity::getUUID))
            .map(borya -> {
                HomeMemory.Home home = borya.home().primaryHome();
                return new HomeOnMap(BlockPos.containing(home.x(), home.lower(), home.z()));
            })
            .orElse(HomeOnMap.NONE);
    }
}
