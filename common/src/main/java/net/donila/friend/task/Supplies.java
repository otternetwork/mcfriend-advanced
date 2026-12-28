// По мотивам Borya Plus (https://github.com/andrermakov2013-ctrl/Borya-plus), с разрешения автора.
package net.donila.friend.task;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.donila.friend.McFriend;
import net.donila.friend.box.Box;
import net.donila.friend.box.ItemSlots;
import net.donila.friend.box.SlotStore;
import net.donila.friend.box.Storage;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.ModEntities;
import net.donila.friend.food.Food;
import net.donila.friend.home.HomeMemory;
import net.donila.friend.platform.Platform;
import net.donila.friend.skills.WorldSkills;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.Remark;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Запасы Бори: сколько в мешке и в хранилищах дома ({@link CraftStock#storages} и хранилища модов
 * {@link CraftStock#modStorages}) еды, дров, камня, угля и слитков,
 * вместе с тем, что лежит в рюкзаках Sophisticated Backpacks в них (и в рюкзаках в рюкзаках, {@link #NESTED}
 * уровня). Только чтение: ничего не берёт, не кладёт и не тратит.
 *
 * <p>Минимумы общие для всех игроков ({@link WorldSkills#supplyMinimum}, меняет любой игрок командой
 * {@code /borya supplies}); 0 - за этой категорией не следить. Когда Боря дома, без дел и рядом игрок, а запаса
 * категории меньше минимума, он говорит об этом ({@code supplies_low}) - раз на категорию, пока её не пополнят,
 * и напоминает не раньше, чем через игровые сутки. Одна фраза за раз; ту же реплику {@link Remark#say2} пускает не
 * чаще раза в 30 минут. Что уже сказано, помнится до перезапуска сервера.
 */
public final class Supplies {
    /** Проверка раз в 30 секунд: сундуки дома перебираются целиком. */
    static final int CHECK = 600;
    /** Напомнить о той же категории, если её так и не пополнили, - через игровые сутки. */
    static final long REMIND = 24000L;
    /** Рюкзак в мешке - 1, рюкзак в нём - 2; глубже не смотрим. */
    static final int NESTED = 2;
    static final double HEARD = 16.0;
    /** Столько же, сколько охватывает поиск хранилищ дома. */
    static final double AROUND_HOME = 24.0;
    // Общий тег 1.21.1 (c:ingots) - на всех трёх лоадерах.
    private static final TagKey<Item> INGOTS = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", "ingots"));
    public static final List<Category> CATEGORIES = List.of(
        new Category("food", "Еда", "съестного", 16, Supplies::food),
        new Category("wood", "Дерево", "дров", 32, stack -> stack.is(ItemTags.LOGS) || stack.is(ItemTags.PLANKS)),
        new Category("stone", "Камень", "камня", 32,
            stack -> stack.is(ItemTags.STONE_TOOL_MATERIALS) || stack.is(ItemTags.STONE_CRAFTING_MATERIALS)),
        new Category("coal", "Уголь", "угля", 8, stack -> stack.is(ItemTags.COALS) || stack.is(Items.COAL_BLOCK)),
        new Category("ingots", "Слитки", "слитков", 0, stack -> stack.is(INGOTS))
    );
    /** Категория - когда о ней сказал; пополнили - запись снимается. */
    private static final Map<String, Long> WARNED = new HashMap<>();

    private Supplies() {
    }

    /**
     * Категория запасов: {@code name} - для списка команды, {@code lack} - в реплике («мало {чего}»), оба - ключи
     * {@code ui_*.json}.
     */
    public record Category(String id, String name, String lack, int fallbackMinimum, Predicate<ItemStack> fits) {
        public int minimum() {
            return WorldSkills.get().supplyMinimum(this.id, this.fallbackMinimum);
        }
    }

    public static void register() {
        Platform.get().events().serverTickEnd(Supplies::tick);
        Platform.get().events().serverStopped(server -> WARNED.clear());
        SuppliesCommand.register();
    }

    /** Еда без вредных и особых эффектов: гнилая плоть, паучий глаз, золотые яблоки - не запас еды. */
    private static boolean food(ItemStack stack) {
        FoodProperties food = stack.get(DataComponents.FOOD);
        return Food.edible(stack) && food != null && food.effects().isEmpty();
    }

    private static void tick(MinecraftServer server) {
        if (server.getTickCount() % CHECK != 0) {
            return;
        }

        for (ServerLevel level : server.getAllLevels()) {
            for (BoryaEntity who : level.getEntities(ModEntities.BORYA, any -> any.isAlive() && !any.isRemoved())) {
                watch(who, level);
            }
        }
    }

    private static void watch(BoryaEntity who, ServerLevel level) {
        HomeMemory.Home home = who.home().home();
        boolean heard = HouseholdChests.playerNearby(who, HEARD) != null;
        if (home == null || !OtherWorld.top(level) || !nearHome(who, home) || !calm(who) || !heard) {
            return;
        }

        long now = level.getGameTime();
        Map<String, Integer> have = count(who, level);
        Category lacking = null;
        for (Category category : CATEGORIES) {
            int minimum = category.minimum();
            if (minimum <= 0 || have.get(category.id()) >= minimum) {
                WARNED.remove(category.id());
                continue;
            }

            Long said = WARNED.get(category.id());
            if (lacking == null && (said == null || now - said >= REMIND)) {
                lacking = category;
            }
        }

        if (lacking == null) {
            return;
        }

        Map<String, String> word = Map.of("чего", lacking.lack());
        if (Remark.say2(who, Lines.SUPPLIES_LOW, null, Set.of(), Set.of(), word)) {
            WARNED.put(lacking.id(), now);
            McFriend.LOGGER.info("Боря: запас «{}» ниже минимума - {} из {}",
                lacking.id(), have.get(lacking.id()), lacking.minimum());
        }
    }

    /** У дома: там, где ищутся его хранилища ({@link WoodenThings#chestHome}), так что их куски загружены. */
    private static boolean nearHome(BoryaEntity who, HomeMemory.Home home) {
        double dx = who.getX() - home.x();
        double dz = who.getZ() - home.z();
        return dx * dx + dz * dz <= AROUND_HOME * AROUND_HOME;
    }

    /** Без дел, ни драки, ни обиды, и сам сейчас не говорит. */
    private static boolean calm(BoryaEntity who) {
        Task task = who.tasks().current();
        return HouseholdChests.mayWork(who) && !who.isPassenger() && !who.enemy().alert() && !who.angry()
            && !who.bubble().say() && (task == null || task instanceof NothingToDo || task instanceof HomeIdle);
    }

    /** Сколько каждой категории в мешке и, если есть дом и Боря в верхнем мире, в загруженных хранилищах дома. */
    public static Map<String, Integer> count(BoryaEntity who, ServerLevel level) {
        Map<String, Integer> have = new HashMap<>();
        for (Category category : CATEGORIES) {
            have.put(category.id(), 0);
        }

        add(have, who.bag());
        if (who.home().home() != null && OtherWorld.top(level)) {
            // Vanilla containers as the orders see them (one half of a double chest, no loot chests).
            for (BlockPos where : CraftStock.storages(who, level)) {
                Container box = Box.at(level, where);
                if (box != null) {
                    add(have, box);
                }
            }

            // Mod storages without a Container (placed backpack, drawers, Occultism) - CraftStock.storages does not
            // list them: only the slots he may take from, the food of a feeding backpack stays the player's. The same
            // list as for the orders, one inventory once.
            for (BlockPos where : CraftStock.modStorages(who, level)) {
                SlotStore store = Storage.handler(level, where);
                if (store != null) {
                    add(have, store);
                }
            }
        }

        return have;
    }

    private static void add(Map<String, Integer> have, Container box) {
        for (int slot = 0; slot < box.getContainerSize(); slot++) {
            add(have, box.getItem(slot), 0);
        }
    }

    private static void add(Map<String, Integer> have, SlotStore store) {
        for (int slot = 0; slot < store.size(); slot++) {
            add(have, store.takeable(slot), 0);
        }
    }

    private static void add(Map<String, Integer> have, ItemStack stack, int depth) {
        if (stack.isEmpty()) {
            return;
        }

        for (Category category : CATEGORIES) {
            if (category.fits().test(stack)) {
                have.merge(category.id(), stack.getCount(), Integer::sum);
                return;
            }
        }

        ItemSlots inside = depth < NESTED ? ItemSlots.inside(stack) : null;
        if (inside != null) {
            for (int slot = 0; slot < inside.size(); slot++) {
                add(have, inside.peek(slot), depth + 1);
            }
        }
    }
}
