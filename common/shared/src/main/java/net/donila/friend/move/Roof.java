package net.donila.friend.move;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap.Types;

// The bedrock roof of a dimension with a ceiling (the Nether). Its heightmaps end on top of the roof (y = logical
// height, 128), so there "the surface above me" is the roof: no teleport, walk or "go up first" may aim at it or into
// its bedrock. Under a roof the ground is looked for near a given height instead (the player's or Borya's feet).
public final class Roof {
    // Vanilla roof bedrock is y 123..127 (logical height minus 5): a pocket in it is no floor either.
    static final int THICKNESS = 5;
    static final int SPAN = 16;

    private Roof() {
    }

    public static boolean has(Level level) {
        return level.dimensionType().hasCeiling();
    }

    // The lowest feet height that is already in or on the roof.
    public static int limit(Level level) {
        return level.getMinBuildHeight() + level.dimensionType().logicalHeight() - THICKNESS;
    }

    public static boolean onOrAbove(Level level, BlockPos feet) {
        return has(level) && feet.getY() >= limit(level);
    }

    // Where the feet stand at x, z: the heightmap top under an open sky; under a roof the standable floor nearest
    // to nearY (up to SPAN up or down) below the roof, or null when there is none.
    public static BlockPos ground(Level level, int x, int z, int nearY, double height) {
        if (!has(level)) {
            return new BlockPos(x, level.getHeight(Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        }

        int top = limit(level) - 1;
        int bottom = level.getMinBuildHeight() + 1;
        for (int d = 0; d <= SPAN; d++) {
            for (int y : new int[]{nearY - d, nearY + d}) {
                if (y <= top && y >= bottom) {
                    BlockPos feet = new BlockPos(x, y, z);
                    if (Terrain.standable(level, feet, height)) {
                        return feet;
                    }
                }
            }
        }

        return null;
    }
}
