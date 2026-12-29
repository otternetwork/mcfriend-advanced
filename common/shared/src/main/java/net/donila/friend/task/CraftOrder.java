package net.donila.friend.task;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Заказ «сделай N штук вещи»: что, сколько, сколько уже сделано и отдано, кто попросил, чего ждёт, что лежит в печке
 * и какой подзаказ (дерево, добыча, шахта) идёт ради него. Только состояние; работу делает {@link CraftOrderTask}.
 * Заказ общий, как и сам Боря: видеть и отменить его может любой игрок, попросивший только получает результат.
 * Всё, что заказ использует или делает, лежит в настоящем мешке, сундуке или печке, а не в NBT заказа: перезапуск,
 * падение сервера или смерть Бори ничего не дублируют и не теряют.
 *
 * <p>По мотивам MrGlany/myfriend-Borya-reborn {@code task/CraftOrder} и Sollarix/mcfriend-advanced PR #289
 * {@code CraftingOrder}; исходный код DoNila.
 */
public final class CraftOrder {
    public static final String SAVED = "CraftOrder";
    public static final int MOST = 64;
    public static final String SUB_WOOD = "wood";
    public static final String SUB_MINE = "mine";
    public static final String SUB_TRIP = "trip";
    private Item item = Items.AIR;
    private int count;
    private int made;
    private int delivered;
    private UUID askedBy;
    private String askedName = "";
    private boolean waiting;
    private Item waitFor = Items.AIR;
    private int waitCount;
    private BlockPos furnace;
    private Item furnaceItem = Items.AIR;
    private int furnaceCount;
    // Сколько готового выходит из одной штуки входа: по нему видно, сколько во входе ещё его.
    private int furnaceMade = 1;
    private String sub = "";
    // Не сохраняется: чем заказ сейчас занят (для окна и строки дела) и какие вещи нужны плану - их не сортируют
    // в сундук, не выкидывают и не съедают.
    private String phase = "";
    private final Set<Item> uses = new HashSet<>();
    /**
     * Тоже только в памяти: что заказ взял из хранилищ дома. Заказ отменили или выполнили - Боря относит
     * оставшееся обратно ({@code CraftOrderTask.giveBack}), а пока не отнёс, мешок это не надевает и не тратит
     * ({@link #reserves}). Отнёс или не вышло ({@link #forgetFetched}) - забывается; clear и новый заказ его не трогают.
     */
    private final Map<Item, Integer> fetched = new LinkedHashMap<>();
    /**
     * Так же в памяти: что заказ сделал (заказанное и промежуточное, без инструмента «сначала себе») и ещё не отдал.
     * Отменили - это тоже из материалов заказа и тоже идёт обратно в сундук, а до того так же не надевается.
     */
    private final Map<Item, Integer> produced = new LinkedHashMap<>();
    /**
     * Тоже в памяти: печка, где при отмене заказа плавилось его ({@link #cancelled}), что из неё выходит и
     * сколько. Боря забирает оттуда готовое и невыплавленный вход - не больше своего - и относит в сундук вместе с
     * остальным взятым.
     */
    private BlockPos backFurnace;
    private Item backFurnaceItem = Items.AIR;
    private int backFurnaceCount;
    private int backFurnaceMade = 1;
    /**
     * Сколько заказанного этот заказ сам положил в сундук (отдать было некому). Это не запас: заказ берёт заказанное
     * из сундуков ({@code CraftOrderTask.plan}) только сверх этого. Новый заказ - с нуля. Сохраняется вместе с
     * «сделано» и «отдано»: иначе после перезапуска он брал бы из сундука своё же и считал второй раз.
     */
    private int putAway;
    private int revision;
    private int number;
    private static int started;

    public boolean active() {
        return this.item != Items.AIR && this.count > 0 && this.delivered < this.count;
    }

    /** Новый заказ. Ложь, если вещь или число не годятся. */
    public boolean start(UUID askedBy, String askedName, Item item, int count) {
        if (item == null || item == Items.AIR || count < 1 || count > MOST) {
            return false;
        }

        this.clear();
        this.item = item;
        this.count = count;
        this.askedBy = askedBy;
        this.askedName = askedName == null ? "" : askedName;
        this.number = ++started;
        this.revision++;
        return true;
    }

    /** Номер заказа с запуска сервера: новый заказ (или загруженный после перезахода) - новый номер. */
    public int number() {
        return this.number;
    }

    public void clear() {
        this.item = Items.AIR;
        this.count = 0;
        this.made = 0;
        this.delivered = 0;
        this.askedBy = null;
        this.askedName = "";
        this.waiting = false;
        this.waitFor = Items.AIR;
        this.waitCount = 0;
        this.furnace = null;
        this.furnaceItem = Items.AIR;
        this.furnaceCount = 0;
        this.furnaceMade = 1;
        this.sub = "";
        this.phase = "";
        this.uses.clear();
        this.putAway = 0;
        this.revision++;
    }

    /**
     * Заказ отменили или он кончился: печку с его плавкой запомнить для возврата ({@link #backFurnace}), сам заказ -
     * очистить.
     */
    public void cancelled() {
        if (this.furnace != null) {
            this.backFurnace = this.furnace;
            this.backFurnaceItem = this.furnaceItem;
            this.backFurnaceCount = this.furnaceCount;
            this.backFurnaceMade = this.furnaceMade;
        }

        this.clear();
    }

    /** Печка, из которой надо забрать плавку отменённого заказа; null - такой нет. */
    public BlockPos backFurnace() {
        return this.backFurnace;
    }

    public Item backFurnaceItem() {
        return this.backFurnaceItem;
    }

    /** Сколько готового отменённый заказ ждал из этой печки. */
    public int backFurnaceCount() {
        return this.backFurnaceCount;
    }

    public int backFurnaceMade() {
        return this.backFurnaceMade;
    }

    /** Из печки отменённого заказа забрал (или забирать нечего). */
    public void backFurnaceDone() {
        this.backFurnace = null;
        this.backFurnaceItem = Items.AIR;
        this.backFurnaceCount = 0;
        this.backFurnaceMade = 1;
    }

    public Item item() {
        return this.item;
    }

    public String itemId() {
        return BuiltInRegistries.ITEM.getKey(this.item).toString();
    }

    public int count() {
        return this.count;
    }

    public int made() {
        return this.made;
    }

    /** Сколько ещё сделать: сделанное и ещё не отданное тоже считается. */
    public int left() {
        return Math.max(0, this.count - this.made);
    }

    public void made(int howMany) {
        if (howMany > 0) {
            this.made += howMany;
            this.revision++;
        }
    }

    public int delivered() {
        return this.delivered;
    }

    /** Сколько сделанного ещё не отдано. */
    public int undelivered() {
        return Math.max(0, Math.min(this.made, this.count) - this.delivered);
    }

    public void delivered(int howMany) {
        if (howMany > 0) {
            this.delivered += howMany;
            // Отданное уже не его: при отмене возвращать только оставшееся.
            this.produced.computeIfPresent(this.item, (item, had) -> had > howMany ? had - howMany : null);
            this.revision++;
        }
    }

    /** Сколько заказанного этот заказ сам положил в сундук ({@link #putAway}). */
    public int putAway() {
        return this.putAway;
    }

    public void putAway(int howMany) {
        if (howMany > 0) {
            this.putAway += howMany;
        }
    }

    public UUID askedBy() {
        return this.askedBy;
    }

    public String askedName() {
        return this.askedName;
    }

    public boolean waiting() {
        return this.waiting;
    }

    public Item waitFor() {
        return this.waitFor;
    }

    public int waitCount() {
        return this.waitCount;
    }

    /** Ждёт вещь от игроков (её нигде не достать). Items.AIR - просто ждёт (застрял, мешок полон). */
    public void waitFor(Item item, int howMany) {
        this.waiting = true;
        this.waitFor = item == null ? Items.AIR : item;
        this.waitCount = Math.max(0, howMany);
        this.revision++;
    }

    public void working() {
        if (this.waiting) {
            this.waiting = false;
            this.waitFor = Items.AIR;
            this.waitCount = 0;
            this.revision++;
        }
    }

    public BlockPos furnace() {
        return this.furnace;
    }

    public Item furnaceItem() {
        return this.furnaceItem;
    }

    public int furnaceCount() {
        return this.furnaceCount;
    }

    /** Сколько готового выходит из одной штуки входа. */
    public int furnaceMade() {
        return this.furnaceMade;
    }

    /** Что заказ оставил плавиться в печке: место, что выйдет, сколько всего и сколько из одной штуки входа. */
    public void furnace(BlockPos where, Item output, int howMany, int madeFromOne) {
        this.furnace = where.immutable();
        this.furnaceItem = output;
        this.furnaceCount = howMany;
        this.furnaceMade = Math.max(1, madeFromOne);
        this.revision++;
    }

    /** В печке его больше ничего нет. */
    public void furnaceDone() {
        this.furnace = null;
        this.furnaceItem = Items.AIR;
        this.furnaceCount = 0;
        this.furnaceMade = 1;
        this.revision++;
    }

    public String sub() {
        return this.sub;
    }

    public void sub(String what) {
        this.sub = what == null ? "" : what;
        this.revision++;
    }

    public String phase() {
        return this.phase;
    }

    public void phase(String what) {
        if (!this.phase.equals(what)) {
            this.phase = what;
            this.revision++;
        }
    }

    public void uses(Set<Item> items) {
        this.uses.clear();
        this.uses.addAll(items);
    }

    /**
     * Нужна ли вещь заказу: её нельзя убирать в сундук, выкидывать и есть, пока заказ идёт, - и взятое из хранилищ
     * со сделанным, пока Боря их не вернул.
     */
    public boolean reserves(ItemStack stack) {
        return !stack.isEmpty()
            && (this.active() && (stack.is(this.item) || this.uses.contains(stack.getItem()))
                || this.fetched.containsKey(stack.getItem())
                || this.produced.containsKey(stack.getItem()));
    }

    /** Заказ взял из хранилища дома столько этой вещи. */
    public void fetched(Item item, int howMany) {
        this.fetched.merge(item, howMany, Integer::sum);
    }

    /** Взятое из хранилищ и ещё не возвращённое: вещь - сколько (меняет {@code CraftOrderTask}). */
    public Map<Item, Integer> fetched() {
        return this.fetched;
    }

    /** Заказ сделал столько этой вещи. */
    public void produced(Item item, int howMany) {
        if (howMany > 0) {
            this.produced.merge(item, howMany, Integer::sum);
        }
    }

    /** Сделанное заказом пошло дальше в дело (на следующий шаг): возвращать его уже нечего. */
    public void usedUp(Item item, int howMany) {
        if (howMany > 0) {
            this.produced.computeIfPresent(item, (made, had) -> had > howMany ? had - howMany : null);
        }
    }

    /** Что вернуть при отмене: взятое из хранилищ и сделанное, ещё не отданное (вещь - сколько, не больше). */
    public Map<Item, Integer> toReturn() {
        Map<Item, Integer> back = new LinkedHashMap<>(this.fetched);
        this.produced.forEach((item, howMany) -> back.merge(item, howMany, Integer::sum));
        return back;
    }

    /** Столько этой вещи уже отнёс обратно: сначала в счёт взятого, остальное - в счёт сделанного. */
    public void returned(Item item, int howMany) {
        int beyondFetched = howMany - this.fetched.getOrDefault(item, 0);
        if (howMany > 0) {
            this.fetched.computeIfPresent(item, (one, had) -> had > howMany ? had - howMany : null);
        }

        this.usedUp(item, beyondFetched);
    }

    /** Забыть взятое и сделанное. */
    public void forgetFetched() {
        this.fetched.clear();
        this.produced.clear();
    }

    /** Меняется при каждом изменении заказа: окно шлёт состояние заново. */
    public int revision() {
        return this.revision;
    }

    public void save(CompoundTag nbt) {
        if (!this.active()) {
            return;
        }

        CompoundTag order = new CompoundTag();
        order.putString("Item", this.itemId());
        order.putInt("Count", this.count);
        order.putInt("Made", this.made);
        order.putInt("Delivered", this.delivered);
        order.putInt("PutAway", this.putAway);
        if (this.askedBy != null) {
            order.putUUID("AskedBy", this.askedBy);
            order.putString("AskedName", this.askedName);
        }

        order.putString("State", this.waiting ? "wait" : "work");
        if (this.waitFor != Items.AIR) {
            order.putString("WaitFor", BuiltInRegistries.ITEM.getKey(this.waitFor).toString());
            order.putInt("WaitCount", this.waitCount);
        }

        if (this.furnace != null) {
            order.putLong("Furnace", this.furnace.asLong());
            order.putString("FurnaceItem", BuiltInRegistries.ITEM.getKey(this.furnaceItem).toString());
            order.putInt("FurnaceCount", this.furnaceCount);
            order.putInt("FurnaceMade", this.furnaceMade);
        }

        if (!this.sub.isEmpty()) {
            order.putString("Sub", this.sub);
        }

        nbt.put(SAVED, order);
    }

    public void load(CompoundTag nbt) {
        this.clear();
        if (!nbt.contains(SAVED, 10)) {
            return;
        }

        CompoundTag order = nbt.getCompound(SAVED);
        Item saved = item(order.getString("Item"));
        String name = order.getString("AskedName");
        if (!this.start(order.hasUUID("AskedBy") ? order.getUUID("AskedBy") : null, name, saved, order.getInt("Count"))) {
            this.clear();
            return;
        }

        this.made = Math.max(0, order.getInt("Made"));
        this.delivered = Math.max(0, Math.min(this.made, order.getInt("Delivered")));
        this.putAway = Math.max(0, Math.min(this.delivered, order.getInt("PutAway")));
        if ("wait".equals(order.getString("State"))) {
            this.waitFor(item(order.getString("WaitFor")), order.getInt("WaitCount"));
        }

        if (order.contains("Furnace", 4)) {
            // В старых сохранениях FurnaceMade нет: тогда из одной штуки - одна.
            int madeFromOne = order.contains("FurnaceMade", 3) ? order.getInt("FurnaceMade") : 1;
            this.furnace(BlockPos.of(order.getLong("Furnace")), item(order.getString("FurnaceItem")),
                order.getInt("FurnaceCount"), madeFromOne);
        }

        this.sub = order.getString("Sub");
        if (!this.active()) {
            this.clear();
        }
    }

    public static Item item(String raw) {
        ResourceLocation id = raw == null || raw.length() > 256 ? null : ResourceLocation.tryParse(raw);
        return id != null && BuiltInRegistries.ITEM.containsKey(id) ? BuiltInRegistries.ITEM.get(id) : Items.AIR;
    }
}
