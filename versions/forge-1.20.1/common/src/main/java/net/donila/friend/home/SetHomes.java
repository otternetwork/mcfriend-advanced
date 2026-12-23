package net.donila.friend.home;

import java.util.ArrayList;
import java.util.List;
import net.donila.friend.platform.Platform;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/**
 * Точки /sethome игроков из TeleportCraft - подсказка, где дом, пока своего дома у Бори нет.
 *
 * <p>Мод не нужен для сборки: TeleportCraft держит точку в постоянных данных игрока, ключи читаются только когда он
 * загружен. Считается точка любого игрока в сети, никто не в приоритете; только в обычном мире.
 */
public final class SetHomes {
    private static final String MOD = "teleportcraft";
    private static final String X = "teleportcraft:homeXCoord";
    private static final String Y = "teleportcraft:homeYCoord";
    private static final String Z = "teleportcraft:homeZCoord";
    private static final String WORLD = "teleportcraft:homeWorld";
    // Насколько точка может быть снаружи стен: /sethome часто ставят у двери.
    private static final int NEAR = 3;

    private SetHomes() {
    }

    public static List<BlockPos> of(ServerLevel level) {
        List<BlockPos> all = new ArrayList<>();
        if (level.dimension() != Level.OVERWORLD || !Platform.get().isModLoaded(MOD)) {
            return all;
        }

        String overworld = Level.OVERWORLD.location().toString();
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
            CompoundTag data = Platform.get().persistentData(player);
            if (data.contains(X, Tag.TAG_DOUBLE)
                && data.contains(Y, Tag.TAG_DOUBLE)
                && data.contains(Z, Tag.TAG_DOUBLE)
                && overworld.equals(data.getString(WORLD))) {
                all.add(BlockPos.containing(data.getDouble(X), data.getDouble(Y), data.getDouble(Z)));
            }
        }

        return all;
    }

    public static boolean near(HomeGuess.Score o, List<BlockPos> setHomes) {
        for (BlockPos p : setHomes) {
            if (p.getY() >= o.zones().lower() - 1
                && p.getY() <= o.zones().top()
                && HomeGuess.nearby(o.zones(), p.getX() + 0.5, p.getZ() + 0.5, NEAR)) {
                return true;
            }
        }

        return false;
    }
}
