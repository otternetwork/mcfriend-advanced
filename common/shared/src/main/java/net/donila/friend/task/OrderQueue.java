// По мотивам Borya Plus (https://github.com/andrermakov2013-ctrl/Borya-plus), с разрешения автора.
package net.donila.friend.task;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.PlayerLanguage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Очередь заказов: что Боря сделает или добудет после нынешнего заказа, по порядку. Заказ общий, как и сам Боря:
 * добавить, убрать и переставить пункт может любой игрок; попросивший только получает сделанное. Когда заказа нет и
 * Боря свободен, первый пункт становится обычным {@link CraftOrder} или {@link MineOrder} - вторая система заказов
 * не нужна. Пункт, за который Боря взяться не может (не знает рецепта, такой блок не добывает, нечем копать), из
 * очереди убирается, и попросивший узнаёт почему - очередь не встаёт. Пока Боря занят, спит, устал или рядом опасно,
 * очередь ждёт. Хранится в NBT Бори под ключом {@link #SAVED}.
 *
 * <p>По мотивам Borya Plus {@code data/BoryaWorldData} (общий список поручений в сохранении, номер у каждого,
 * отмена любым) и {@code order/OrderExecutionMonitor} (сообщить попросившему, что с его поручением).
 */
public final class OrderQueue {
    public static final String SAVED = "OrderQueue";
    public static final int MOST = 6;
    static final String CRAFT = OrderState.CRAFT;
    static final String MINE = OrderState.MINE;
    private final List<Entry> entries = new ArrayList<>();
    private int numbered;
    private int revision;

    /**
     * Пункт очереди: что (craft - сделать вещь, mine - добыть блок), какая вещь, сколько, кто попросил и где он стоял
     * (там Боря ищет блоки для добычи). number - номер пункта в этой очереди с запуска сервера: окно называет пункт
     * им, а не местом в списке, чтобы два игрока разом не убрали не то.
     */
    public record Entry(int number, String kind, String item, int count, UUID askedBy, String askedName, BlockPos center) {
    }

    public List<Entry> entries() {
        return List.copyOf(this.entries);
    }

    public boolean isEmpty() {
        return this.entries.isEmpty();
    }

    public boolean full() {
        return this.entries.size() >= MOST;
    }

    /** Меняется при каждом изменении очереди: окно шлёт её заново. */
    public int revision() {
        return this.revision;
    }

    /** Добавить в конец. Ложь, если очередь полна или пункт не годится. */
    public boolean add(String kind, Item item, int count, UUID askedBy, String askedName, BlockPos center) {
        if (this.full() || item == null || item == Items.AIR || askedBy == null || center == null || !fits(kind, item, count)) {
            return false;
        }

        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        this.entries.add(new Entry(++this.numbered, kind, id, count, askedBy, askedName == null ? "" : askedName, center.immutable()));
        this.revision++;
        return true;
    }

    public Entry remove(int number) {
        int index = this.indexOf(number);
        if (index < 0) {
            return null;
        }

        this.revision++;
        return this.entries.remove(index);
    }

    /** Сдвинуть пункт на одно место: by -1 - раньше, 1 - позже. Ложь, если двигать некуда. */
    public boolean move(int number, int by) {
        int index = this.indexOf(number);
        int to = index + Integer.signum(by);
        if (index < 0 || to < 0 || to >= this.entries.size()) {
            return false;
        }

        this.entries.add(to, this.entries.remove(index));
        this.revision++;
        return true;
    }

    private int indexOf(int number) {
        for (int i = 0; i < this.entries.size(); i++) {
            if (this.entries.get(i).number() == number) {
                return i;
            }
        }

        return -1;
    }

    private static boolean fits(String kind, Item item, int count) {
        if (CRAFT.equals(kind)) {
            return count >= 1 && count <= CraftOrder.MOST;
        } else if (MINE.equals(kind)) {
            return item instanceof BlockItem && count >= 1 && count <= Orders.MINE_MOST;
        } else {
            return false;
        }
    }

    // ---- работа ----

    /** Раз в секунду: заказа нет, Боря свободен и рядом не опасно - взяться за первый пункт очереди. */
    public static void next(BoryaEntity borya) {
        OrderQueue queue = borya.orderQueue();
        if (queue.isEmpty() || borya.craftOrder().active() || borya.mineOrder().active() || !(borya.level() instanceof ServerLevel world3)) {
            return;
        }

        if (!Orders.notFree(borya).isEmpty() || Foe.nearbyDangerous(borya)) {
            return;
        }

        Entry head = queue.entries.get(0);
        String cannot = start(borya, world3, head);
        queue.entries.remove(0);
        queue.revision++;
        ServerPlayer asker = world3.getServer().getPlayerList().getPlayer(head.askedBy());
        ItemStack thing = new ItemStack(CraftOrder.item(head.item()), Math.max(1, Math.min(64, head.count())));
        if (!cannot.isEmpty()) {
            McFriend.LOGGER.info("Боря: очередь заказов — не берусь за {} × {}: {}", new Object[]{head.item(), head.count(), cannot});
            if (asker != null) {
                asker.sendSystemMessage(
                    Component.literal(PlayerLanguage.tr(asker, "Боря, заказ из очереди не взять:") + " ")
                        .append(thing.getHoverName())
                        .append(" - " + PlayerLanguage.tr(asker, cannot))
                );
            }

            return;
        }

        if (borya.switched("ходить за мной")) {
            borya.flip("ходить за мной", false);
        }

        McFriend.LOGGER.info("Боря: очередь заказов — взялся за {} × {}, попросил {}", new Object[]{head.item(), head.count(), head.askedName()});
        if (asker != null) {
            asker.sendSystemMessage(
                Component.literal(PlayerLanguage.tr(asker, "Боря, взялся за заказ из очереди:") + " ").append(thing.getHoverName()).append(" ×" + head.count())
            );
            if (asker.serverLevel() == world3 && asker.distanceTo(borya) <= Orders.FAR) {
                borya.answer2(CRAFT.equals(head.kind()) ? Lines.CRAFT_ORDER_START : Lines.MINE_ORDER_START, asker);
            }
        }
    }

    // Пустая строка - заказ начат, иначе почему за него не взяться (по-русски).
    private static String start(BoryaEntity borya, ServerLevel world3, Entry head) {
        Item item = CraftOrder.item(head.item());
        if (CRAFT.equals(head.kind())) {
            if (item == Items.AIR || !CraftPlanner.knows(CraftPlanner.index(world3.getRecipeManager(), world3.registryAccess()), item)) {
                return "Боря не знает, как это сделать";
            }

            return borya.craftOrder().start(head.askedBy(), head.askedName(), item, head.count()) ? "" : "Такую вещь не заказать";
        }

        if (!(item instanceof BlockItem blockItem)) {
            return "Такой блок Боря не добывает";
        }

        String cannot = MineOrderTask.cannotFor(borya, blockItem.getBlock(), "");
        if (!cannot.isEmpty()) {
            return cannot;
        }

        return borya.mineOrder().start(head.askedBy(), head.center(), blockItem.getBlock(), head.count()) ? "" : "Такой блок Боря не добывает";
    }

    // ---- сохранение ----

    public void save(CompoundTag nbt) {
        if (this.entries.isEmpty()) {
            return;
        }

        ListTag list = new ListTag();
        for (Entry entry : this.entries) {
            CompoundTag saved = new CompoundTag();
            saved.putString("Kind", entry.kind());
            saved.putString("Item", entry.item());
            saved.putInt("Count", entry.count());
            saved.putUUID("AskedBy", entry.askedBy());
            saved.putString("AskedName", entry.askedName());
            saved.putLong("Center", entry.center().asLong());
            list.add(saved);
        }

        nbt.put(SAVED, list);
    }

    public void load(CompoundTag nbt) {
        this.entries.clear();
        this.revision++;
        ListTag list = nbt.getList(SAVED, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag saved = list.getCompound(i);
            if (saved.hasUUID("AskedBy") && saved.contains("Center", Tag.TAG_LONG)) {
                // Негодный пункт (вещь пропала вместе с модом) просто не загружается.
                this.add(
                    saved.getString("Kind"),
                    CraftOrder.item(saved.getString("Item")),
                    saved.getInt("Count"),
                    saved.getUUID("AskedBy"),
                    saved.getString("AskedName"),
                    BlockPos.of(saved.getLong("Center"))
                );
            }
        }
    }
}
