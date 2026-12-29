package net.donila.friend.task;

import net.donila.friend.box.Storage;
import net.donila.friend.module.FriendModule;
import net.donila.friend.module.FriendModules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;

public final class Butchercraft implements FriendModule {
    private static final String ID = "butchercraft";
    private static final String MEAT_STOCK = "Боря: мясо";

    public static void register() {
        FriendModules.define(ID + ".carcasses", "true");
        FriendModules.define(ID + ".meatStock", "true");
        FriendModules.define(ID + ".diary", "true");
        FriendModules.register(ID, ID, Butchercraft::new);
    }

    @Override
    public String id() {
        return ID;
    }

    static boolean option(String key) {
        return FriendModules.enabled(ID) && FriendModules.option(ID, true)
            && FriendModules.option(ID + "." + key, true);
    }

    public static boolean carcass(ItemStack stack) {
        return !stack.isEmpty() && (stack.getTags().anyMatch(tag ->
            tag.location().getNamespace().equals(ID) && tag.location().getPath().endsWith("_carcass"))
            || itemPath(stack).endsWith("_carcass"));
    }

    static boolean meat(ItemStack stack) {
        if (stack.isEmpty() || carcass(stack)) return false;
        String path = itemPath(stack);
        if (path.isEmpty()) return false;
        return stack.getTags().anyMatch(tag -> {
            String name = tag.location().getPath();
            String namespace = tag.location().getNamespace();
            return namespace.equals(ID) && name.equals("any_meat_raw")
                || (namespace.equals("forge") || namespace.equals("c") || namespace.equals(ID))
                    && (name.equals("raw_meat") || name.startsWith("raw_meat/")
                    || name.equals("raw_meats") || name.startsWith("raw_meats/"))
                || namespace.equals("c") && name.startsWith("item/") && name.endsWith("/raw");
        }) || path.startsWith("raw_") || path.equals("beef_ribs") || path.equals("beef_roast")
            || path.equals("beef_scraps") || path.equals("beef_stewmeat") || path.equals("chicken_breast")
            || path.equals("pork_rib");
    }

    static boolean knife(ItemStack stack) {
        return !stack.isEmpty() && itemPath(stack).equals("butcher_knife");
    }

    private static String itemPath(ItemStack stack) {
        var key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return key.getNamespace().equals(ID) ? key.getPath() : "";
    }

    // Мясной склад - любое хранилище Бори (сундук, бочка, железный сундук) с этим именем, но не двойной сундук.
    // TYPE есть не у каждого блока с сундуком внутри: без hasProperty getValue бросит исключение.
    static boolean meatStock(Level level, BlockPos pos) {
        if (!option("meatStock")) return false;
        if (!Storage.is(level, pos) || !(level.getBlockEntity(pos) instanceof BaseContainerBlockEntity container)) return false;
        BlockState state = level.getBlockState(pos);
        if (state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) return false;
        return container.hasCustomName() && MEAT_STOCK.equals(container.getName().getString());
    }
}
