package net.donila.friend.home;

import net.donila.friend.McFriend;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Landscape blocks ({@code #mcfriend:landscape}: dirt, grass, sand, gravel, clay...). A player who places them
 * shapes the ground, he does not build: they stay in {@link Placed}, so Borya never digs through them, but they are
 * no sign of a house for {@link HomeGuess}, of time spent at home for {@link Presence} or of fresh building for
 * {@link HomeEvents}. Judged by the block that stands there now.
 */
public final class Landscape {
    public static final TagKey<Block> TAG = TagKey.create(Registries.BLOCK, McFriend.id("landscape"));

    private Landscape() {
    }

    public static boolean is(BlockState state) {
        return state.is(TAG);
    }

    /** A block in a chunk that is not loaded is not looked at and is no landscape, as before this rule. */
    public static boolean at(ServerLevel level, BlockPos pos) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk != null && is(chunk.getBlockState(pos));
    }
}
