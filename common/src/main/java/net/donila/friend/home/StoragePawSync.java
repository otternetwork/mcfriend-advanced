package net.donila.friend.home;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.donila.friend.platform.Platform;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

// Лапки на Бориных хранилищах (StorageMarks) видят все игроки: раз в секунду каждому - отметки его мира в пределах
// SAW блоков, и только если они изменились (как BoryaBedSync с кроватью).
public final class StoragePawSync {
    private static final int EVERY = 20;
    private static final double SAW = 48.0;
    private static final Map<UUID, Sent> SENT_OFF = new HashMap<>();

    private StoragePawSync() {
    }

    private record Sent(ResourceLocation dimension, long[] marks) {
    }

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % EVERY != 0) {
            return;
        }

        for (ServerLevel world3 : server.getAllLevels()) {
            List<ServerPlayer> players = world3.players();
            if (players.isEmpty()) {
                continue;
            }

            StorageMarks data = StorageMarks.of(world3);
            data.forgetGone(world3);
            data.joinHalves(world3);
            long[] all = data.all();
            ResourceLocation dimension = world3.dimension().location();
            for (ServerPlayer player : players) {
                long[] near = Arrays.stream(all)
                    .filter(packed -> BlockPos.of(packed).distToCenterSqr(player.position()) <= SAW * SAW)
                    .sorted()
                    .toArray();
                Sent before = SENT_OFF.get(player.getUUID());
                if ((before == null || !before.dimension().equals(dimension) || !Arrays.equals(before.marks(), near))
                    && Platform.get().canSend(player, StoragePaws.TYPE)) {
                    Platform.get().sendToPlayer(player, new StoragePaws(dimension, near));
                    SENT_OFF.put(player.getUUID(), new Sent(dimension, near));
                }
            }
        }
    }

    public static void forgets(ServerPlayer player) {
        SENT_OFF.remove(player.getUUID());
    }
}
