package net.donila.friend.box;

import net.donila.friend.McFriend;
import net.donila.friend.module.FriendModule;
import net.donila.friend.module.FriendModules;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

// Кухня Cooking for Blockheads как хранилище еды. Холодильник, тумба (counter) и шкафчик (cabinet) - не Container, а
// слоты Balm (27, у тумбы с улучшением 54), которые лоадер отдаёт как IItemHandler / Transfer API, поэтому Storage
// уже видит их своим хранилищем (вид HANDLER), и еду дома Боря ищет и в них. Своё правило поверх общего (SAME_ITEM):
// в пустой слот кухни он кладёт только еду, к такому же предмету - что угодно, брать - откуда угодно. Так кухня
// работает как кладовая, а не как склад для булыжника. Нижний и верхний холодильники - каждый свои 27 слотов
// (getContainer, не общий), содержимое не считается дважды. Ломать кухню по дороге нельзя: её блоки в теге
// mcfriend:furniture (Terrain.furniture). Выключатель cookingforblockheads.storage=false - общее правило ядра.
public final class KitchenStorage implements FriendModule {
    private static final String ID = "cookingforblockheads.storage";
    private static final String MOD = "cookingforblockheads";

    private static final SlotStore.Policy FOOD_INTO_EMPTY = new SlotStore.Policy() {
        @Override
        public boolean mayPut(ItemStack there, ItemStack stack) {
            return there.isEmpty() ? stack.has(DataComponents.FOOD) : ItemStack.isSameItemSameComponents(there, stack);
        }

        @Override
        public boolean mayTake(ItemStack there) {
            return true;
        }
    };

    public static void register() {
        FriendModules.register(ID, MOD, KitchenStorage::new);
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public void init() {
        Storage.policy(KitchenStorage::kitchenStorage, FOOD_INTO_EMPTY);
        McFriend.LOGGER.info("Cooking for Blockheads kitchen storage rules ready");
    }

    // fridge, counter, cabinet и их цветные варианты (white_fridge, ..., black_cabinet).
    private static boolean kitchenStorage(BlockState state) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        String path = id.getPath();
        return id.getNamespace().equals(MOD)
            && (path.endsWith("fridge") || path.endsWith("counter") || path.endsWith("cabinet"));
    }
}
