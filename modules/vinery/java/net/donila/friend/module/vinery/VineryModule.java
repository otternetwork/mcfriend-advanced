package net.donila.friend.module.vinery;

import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.module.FriendModule;
import net.donila.friend.module.FriendModules;
import net.donila.friend.talk.Remark;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * Let's Do Vinery: ripe grape bushes, jungle grape vines, grapevine stems and lattices in the garden (Farming).
 * Blocks from mcfriend:hand_harvest are picked like a player does it, by the block's own use with an empty hand
 * (the loader's fake player, VineryInteraction): the mod drops the grapes and sets the age back, the plant stays.
 */
public final class VineryModule implements FriendModule {
    private static final String ID = "vinery";
    private static final TagKey<Block> HAND_HARVEST = TagKey.create(Registries.BLOCK, McFriend.id("hand_harvest"));
    private static Interaction interaction;

    public interface Interaction {
        boolean pick(BoryaEntity borya, ServerLevel level, BlockPos pos);
    }

    public static void register(Interaction nativeInteraction) {
        FriendModules.register(ID, ID, () -> {
            interaction = nativeInteraction;
            return new VineryModule();
        });
    }

    @Override public String id() { return ID; }

    // Ripe = the age property at its maximum: 3 for bushes and jungle vines, 4 for stems and lattices. A younger
    // bush gives 0-1 grapes when used, so he waits for the full crop.
    public static boolean ripeGrapes(BlockState state) {
        return FriendModules.enabled(ID) && state.is(HAND_HARVEST) && fullAge(state);
    }

    private static boolean fullAge(BlockState state) {
        for (Property<?> property : state.getProperties()) {
            if ("age".equals(property.getName()) && property instanceof IntegerProperty age) {
                int most = age.getPossibleValues().stream().mapToInt(Integer::intValue).max().orElse(-1);
                return state.getValue(age) == most;
            }
        }
        return false;
    }

    public static boolean pick(BoryaEntity who, ServerLevel level, BlockPos pos) {
        if (interaction == null || !FriendModules.enabled(ID)) return false;
        return interaction.pick(who, level, pos);
    }

    public static void say(BoryaEntity who, String line) {
        Remark.say2(who, McFriend.id(line), null);
    }
}
