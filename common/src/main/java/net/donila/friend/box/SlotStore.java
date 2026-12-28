package net.donila.friend.box;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.donila.friend.McFriend;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

// Хранилище мода на одном месте (Storage.Kind.HANDLER) - то, через что Боря в него кладёт и из него берёт.
// Брать заново (Storage.handler) прямо перед каждым переносом: блок могли сломать или заменить.
// Правила переноса: сначала simulate, потом то же самое по-настоящему, и что мод вернул, остаётся у Бори; в чужие
// стопки, NBT и поля не пишем, только insert/extract самого мода. Слот принимает не больше, чем в нём видно места
// (limit - сколько лежит): ящик с улучшением «пустота» (void) говорит «приму», когда полон, и уничтожает лишнее, а
// так Боря кладёт только туда, где предмет правда ляжет. Если после переноса предметов в хранилище стало меньше, чем
// мод взял (уничтожил фильтром), Боря сюда больше не кладёт до перезапуска сервера (voiding), брать - можно.
public final class SlotStore {
    // Где мод уничтожил то, что взял. Только в памяти: после перезапуска проверка повторится сама.
    private static final Set<GlobalPos> VOIDING = ConcurrentHashMap.newKeySet();
    private final Level level;
    private final BlockPos where;
    private final ItemSlots slots;
    private final Policy policy;

    SlotStore(Level level, BlockPos where, ItemSlots slots, Policy policy) {
        this.level = level;
        this.where = where.immutable();
        this.slots = slots;
        this.policy = policy;
    }

    // Что Боря может делать с хранилищем этого рода. Своя для каждого мода (Storage.policy): ящики, хранилище
    // Occultism и рюкзак уточняют её потом.
    public interface Policy {
        // Можно ли класть stack в слот, где сейчас лежит there (там может быть пусто; для запертого слота мода - его
        // предмет, ItemSlots.label).
        boolean mayPut(ItemStack there, ItemStack stack);

        // Можно ли брать из слота, где лежит there.
        boolean mayTake(ItemStack there);
    }

    // Общее правило для любого обработчика: класть только туда, где уже лежит тот же предмет (так игроки и
    // пользуются ящиками - каждый под свой предмет, - и так ничего не ляжет в слот, о котором Боря не знает, для
    // чего он), брать - из любого слота.
    public static final Policy SAME_ITEM = new Policy() {
        @Override
        public boolean mayPut(ItemStack there, ItemStack stack) {
            return !there.isEmpty() && ItemStack.isSameItemSameComponents(there, stack);
        }

        @Override
        public boolean mayTake(ItemStack there) {
            return true;
        }
    };

    public BlockPos where() {
        return this.where;
    }

    // Чьё это содержимое (ItemSlots.inventory): тот же объект у другого блока - тот же запас. Сравнивать по ссылке.
    public Object inventory() {
        return this.slots.inventory();
    }

    public int size() {
        return this.slots.size();
    }

    // Копия того, что лежит в слоте: смотреть и решать, что взять.
    public ItemStack look(int slot) {
        return this.slots.peek(slot).copy();
    }

    // Сколько тут того, что Боря может взять (count и has не считают слоты, из которых брать нельзя).
    public int count(Predicate<ItemStack> fits) {
        int total = 0;

        for (int slot = 0; slot < this.slots.size(); slot++) {
            ItemStack there = this.slots.peek(slot);
            if (!there.isEmpty() && this.mayTake(slot, there) && fits.test(there)) {
                total += there.getCount();
            }
        }

        return total;
    }

    public boolean has(Predicate<ItemStack> fits) {
        for (int slot = 0; slot < this.slots.size(); slot++) {
            ItemStack there = this.slots.peek(slot);
            if (!there.isEmpty() && this.mayTake(slot, there) && fits.test(there)) {
                return true;
            }
        }

        return false;
    }

    // What lies in the slot if Borya may take it (the same rule as count and has), else EMPTY - for counting what is
    // inside, backpacks in the slot included. Only to look at: the stack may be the mod's own contents.
    public ItemStack takeable(int slot) {
        ItemStack there = this.slots.peek(slot);
        return !there.isEmpty() && this.mayTake(slot, there) ? there : ItemStack.EMPTY;
    }

    // Правило рода и сам мод (ItemSlots.mayTake) - оба пускают брать из этого слота.
    private boolean mayTake(int slot, ItemStack there) {
        return this.policy.mayTake(there) && this.slots.mayTake(slot);
    }

    private int total(Predicate<ItemStack> fits) {
        int total = 0;

        for (int slot = 0; slot < this.slots.size(); slot++) {
            ItemStack there = this.slots.peek(slot);
            if (!there.isEmpty() && fits.test(there)) {
                total += there.getCount();
            }
        }

        return total;
    }

    // Сколько из stack легло бы сюда сейчас (только simulate) - для поиска, куда нести.
    public int room(ItemStack stack) {
        if (stack.isEmpty() || this.voiding()) {
            return 0;
        }

        int room = 0;

        for (int slot : this.order(stack)) {
            if (room >= stack.getCount()) {
                break;
            }

            room += this.fits(slot, stack.copyWithCount(stack.getCount() - room));
        }

        return room;
    }

    // Слоты, куда пробовать класть stack: сначала те, что под него (ItemSlots.label: он там лежит или под него
    // заперто), потом остальные по порядку - пустые пойдут в ход, только если их пускает правило рода.
    private int[] order(ItemStack stack) {
        int size = this.slots.size();
        int[] order = new int[size];
        int next = 0;

        for (int slot = 0; slot < size; slot++) {
            if (this.labelled(slot, stack)) {
                order[next++] = slot;
            }
        }

        for (int slot = 0; slot < size; slot++) {
            if (!this.labelled(slot, stack)) {
                order[next++] = slot;
            }
        }

        return order;
    }

    private boolean labelled(int slot, ItemStack stack) {
        ItemStack label = this.slots.label(slot);
        return !label.isEmpty() && ItemStack.isSameItemSameComponents(label, stack);
    }

    // Положить stack; вернёт то, что не легло (сам stack не меняется).
    // В каждый слот первым кладётся один предмет и проверяется, что он правда лёг: simulate улучшения «пустота» может
    // врать («приму»), и тогда пропадает только этот один, а не целая стопка до проверки.
    public ItemStack put(ItemStack stack) {
        ItemStack left = stack.copy();
        if (left.isEmpty() || this.voiding()) {
            return left;
        }

        for (int slot : this.order(stack)) {
            if (left.isEmpty()) {
                break;
            }

            if (this.fits(slot, left) <= 0) {
                continue;
            }

            int probe = this.insertChecked(slot, left, 1);
            if (probe < 0) {
                break;
            }

            if (probe == 0 || left.isEmpty()) {
                continue;
            }

            int offer = this.fits(slot, left);
            if (offer > 0 && this.insertChecked(slot, left, offer) < 0) {
                break;
            }
        }

        return left;
    }

    // Положить count из left в слот по-настоящему; left уменьшается на то, что мод взял. Вернёт, сколько взял, или
    // -1, если в хранилище прибавилось меньше (мод уничтожил взятое): тогда сюда больше не кладём (voiding).
    private int insertChecked(int slot, ItemStack left, int count) {
        ItemStack sample = left.copy();
        int before = this.total(s -> ItemStack.isSameItemSameComponents(s, sample));
        ItemStack back = this.slots.insert(slot, left.copyWithCount(count), false);
        int went = count - Math.min(back.getCount(), count);
        if (went <= 0) {
            return 0;
        }

        left.shrink(went);
        int after = this.total(s -> ItemStack.isSameItemSameComponents(s, sample));
        if (after - before < went) {
            VOIDING.add(GlobalPos.of(this.level.dimension(), this.where));
            McFriend.LOGGER.warn(
                "Боря: хранилище {} взяло {} шт. {}, а прибавилось {}: больше сюда не кладу",
                this.where.toShortString(), went, sample.getItem(), after - before
            );
            return -1;
        }

        return went;
    }

    // Из from сюда, как Box.move: не больше howMany того, что подходит под fits. Вернёт, сколько легло.
    public int putFrom(Container from, Predicate<ItemStack> fits, int howMany) {
        int moved = 0;

        for (int slot = 0; slot < from.getContainerSize() && moved < howMany; slot++) {
            ItemStack stack = from.getItem(slot);
            if (!stack.isEmpty() && fits.test(stack)) {
                int want = Math.min(stack.getCount(), howMany - moved);
                int went = want - this.put(stack.copyWithCount(want)).getCount();
                if (went > 0) {
                    stack.shrink(went);
                    from.setItem(slot, stack.isEmpty() ? ItemStack.EMPTY : stack);
                    moved += went;
                }
            }
        }

        if (moved > 0) {
            from.setChanged();
        }

        return moved;
    }

    // Отсюда в into, как Box.move: не больше howMany того, что подходит под fits. Вернёт, сколько взял.
    // В слоте ящика может быть больше стопки, а takeSlot берёт не больше стопки за раз: из такого слота - по кругу.
    public int take(Predicate<ItemStack> fits, int howMany, Container into) {
        int moved = 0;

        for (int slot = 0; slot < this.slots.size() && moved < howMany; slot++) {
            int went = 1;
            while (went > 0 && moved < howMany) {
                ItemStack there = this.slots.peek(slot);
                went = there.isEmpty() || !fits.test(there) ? 0 : this.takeSlot(slot, howMany - moved, into);
                moved += went;
            }
        }

        return moved;
    }

    // Из одного слота в into не больше amount (и не больше стопки предмета). Сначала simulate - сколько отдаст мод и
    // сколько влезет в into, - потом ровно столько по-настоящему. Если into вдруг принял меньше, остаток идёт
    // обратно в тот же слот, потом - по правилам put в любой (хранилище Occultism после взятия может убрать
    // опустевший слот, и всё за ним сдвигается), а если и туда нельзя - падает у хранилища: ничего не пропадает.
    public int takeSlot(int slot, int amount, Container into) {
        ItemStack there = this.slots.peek(slot);
        if (there.isEmpty() || amount <= 0 || !this.mayTake(slot, there)) {
            return 0;
        }

        int want = Math.min(amount, Math.min(there.getCount(), there.getMaxStackSize()));
        ItemStack offer = this.slots.extract(slot, want, true);
        if (offer.isEmpty() || !ItemStack.isSameItemSameComponents(offer, there)) {
            return 0;
        }

        int take = Math.min(Math.min(offer.getCount(), want), Box.room(into, offer));
        if (take <= 0) {
            return 0;
        }

        ItemStack got = this.slots.extract(slot, take, false);
        if (got.isEmpty()) {
            return 0;
        }

        int left = Box.fit(into, got);
        into.setChanged();
        if (left > 0) {
            ItemStack back = this.slots.insert(slot, got.copyWithCount(left), false);
            if (!back.isEmpty()) {
                back = this.put(back);
            }

            if (!back.isEmpty()) {
                McFriend.LOGGER.warn(
                    "Боря: хранилище {} не приняло назад {} шт. {}: оставил рядом",
                    this.where.toShortString(), back.getCount(), back.getItem()
                );
                Block.popResource(this.level, this.where, back);
            }
        }

        return got.getCount() - left;
    }

    // Сколько из stack ляжет в этот слот: правило рода (по тому, подо что слот), сам мод, видимое место в слоте и
    // что скажет simulate.
    private int fits(int slot, ItemStack stack) {
        ItemStack there = this.slots.peek(slot);
        if (!this.policy.mayPut(this.slots.label(slot), stack) || !this.slots.mayPut(slot, stack)) {
            return 0;
        }

        int room = this.slots.limit(slot) - there.getCount();
        if (room <= 0) {
            return 0;
        }

        int offer = Math.min(stack.getCount(), room);
        ItemStack rest = this.slots.insert(slot, stack.copyWithCount(offer), true);
        return offer - Math.min(rest.getCount(), offer);
    }

    private boolean voiding() {
        return VOIDING.contains(GlobalPos.of(this.level.dimension(), this.where));
    }
}
