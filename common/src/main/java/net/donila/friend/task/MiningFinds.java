package net.donila.friend.task;

import java.util.List;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.skills.MineProgress;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.Enchantments;

// Навык «Находки»: изредка из выкопанной руды выпадает полезная зачарованная книга или золотое яблоко.
// Находка - настоящий предмет на месте руды: Боря поднимает её вместе с рудой (underBack), а не получает в мешок сразу.
// Поднятая находка числится его добычей (Pickaxe.mines), так что уходит в сундук (OreIntoChest.carry) вместе с рудой.
// По мотивам MrGlany/myfriend-Borya-reborn task/MiningFinds (код DoNila).
public final class MiningFinds {
    // Шанс на каждый блок руды. У MrGlany 6%: за поход в 32 блока это две находки, многовато.
    static final double CHANCE = 0.025;
    // Починки нет нарочно: книга с ней с каждого похода - уже слишком щедро.
    private static final List<ResourceKey<Enchantment>> USEFUL = List.of(
        Enchantments.EFFICIENCY,
        Enchantments.UNBREAKING,
        Enchantments.FORTUNE,
        Enchantments.SHARPNESS,
        Enchantments.PROTECTION,
        Enchantments.POWER,
        Enchantments.FEATHER_FALLING
    );
    static final List<Item> ITEMS = List.of(Items.ENCHANTED_BOOK, Items.GOLDEN_APPLE);
    private static final String[] SAYS = new String[]{
        "Ой, в руде что-то было! Возьму с собой.",
        "Смотри-ка, что из камня выпало! Это я тебе принесу."
    };

    private MiningFinds() {
    }

    // До world3.destroyBlock: находка ложится в клетку руды, и underBack поднимает её вместе с рудой.
    static MiningFinds.Find maybe(BoryaEntity who, ServerLevel world3, BlockPos ore) {
        if (!MineProgress.take("находки") || who.getRandom().nextDouble() >= CHANCE) {
            return null;
        }

        ItemStack what = reward(who.getRandom(), world3.registryAccess());
        ItemEntity lying = new ItemEntity(world3, ore.getX() + 0.5, ore.getY() + 0.5, ore.getZ() + 0.5, what.copy());
        lying.setDefaultPickUpDelay();
        world3.addFreshEntity(lying);
        who.bubble().say2(SAYS[who.getRandom().nextInt(SAYS.length)]);
        McFriend.LOGGER.info("Боря: находка — {} в {}", what.getHoverName().getString(), ore.toShortString());
        return new MiningFinds.Find(lying, what.getItem());
    }

    // После underBack: поднял - находка в счёте его добычи; мешок полон - лежит на земле, её может взять кто угодно.
    static void picked(BoryaEntity who, MiningFinds.Find find) {
        if (find != null && !find.lying().isAlive()) {
            who.pickaxe().mines(find.what(), 1);
        }
    }

    static ItemStack reward(RandomSource random, RegistryAccess registries) {
        if (random.nextBoolean()) {
            return new ItemStack(Items.GOLDEN_APPLE);
        }

        Holder<Enchantment> which = registries.registryOrThrow(Registries.ENCHANTMENT)
            .getHolderOrThrow(USEFUL.get(random.nextInt(USEFUL.size())));
        int level = 1 + random.nextInt(Math.min(3, which.value().getMaxLevel()));
        return EnchantedBookItem.createForEnchantment(new EnchantmentInstance(which, level));
    }

    record Find(ItemEntity lying, Item what) {
    }
}
