package net.donila.friend.box;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

// Слоты хранилища мода, которое не Container: Forge IItemHandler (ящики Storage Drawers, хранилище Occultism,
// поставленный рюкзак Sophisticated Backpacks). common не видит Forge, поэтому слоты отдаёт лоадер (install), а
// здесь только то, что Боре от них нужно. Каждый вызов идёт прямо в обработчик мода: пределы, замки, фильтры и
// пометку «изменено» держит он сам. Класть и брать - только через SlotStore.
public interface ItemSlots {
    int size();

    // Что лежит в слоте. Только смотреть: эту стопку менять нельзя, она может быть самим содержимым мода.
    ItemStack peek(int slot);

    // Сколько всего может лежать в слоте; у ящиков - больше 64.
    int limit(int slot);

    // Положить; вернёт то, что не легло.
    ItemStack insert(int slot, ItemStack stack, boolean simulate);

    // Взять до amount; вернёт взятое.
    ItemStack extract(int slot, int amount, boolean simulate);

    // Под какой предмет слот, даже когда в нём пусто (запертый ящик помнит свой предмет при нуле): по нему правило
    // рода (SlotStore.Policy) решает, класть ли. Без своего чтения мода - то, что лежит. Только смотреть.
    default ItemStack label(int slot) {
        return peek(slot);
    }

    // Пускает ли сам мод сейчас Борю класть stack в этот слот (улучшения, фильтры - что видно по его API, только
    // чтение). Без своего чтения мода - да: решают insert и правило рода.
    default boolean mayPut(int slot, ItemStack stack) {
        return true;
    }

    // То же для того, чтобы брать из слота (и считать то, что в нём, своим запасом).
    default boolean mayTake(int slot) {
        return true;
    }

    // Чьё это содержимое: один и тот же объект у двух блоков - один и тот же запас, считать его надо один раз.
    // Сравнивать только по ссылке (==).
    default Object inventory() {
        return this;
    }

    // Слоты блока или null, если у него их нет (или лоадер их не даёт).
    static ItemSlots of(BlockEntity entity) {
        Source source = Holder.source;
        return source == null || entity == null ? null : source.of(entity);
    }

    static void install(Source source) {
        Holder.source = source;
    }

    interface Source {
        ItemSlots of(BlockEntity entity);
    }

    // Что лежит внутри вещи-рюкзака (Sophisticated Backpacks) или null, если это не рюкзак, он пустой или лоадер его
    // не читает (на 1.21.1 мод есть только на NeoForge). Только смотреть (peek): класть и брать через эти слоты
    // нельзя - вещь лежит в мешке или сундуке.
    static ItemSlots inside(ItemStack stack) {
        ItemSource items = Holder.items;
        return items == null || stack == null || stack.isEmpty() ? null : items.inside(stack);
    }

    static void installItems(ItemSource items) {
        Holder.items = items;
    }

    interface ItemSource {
        ItemSlots inside(ItemStack stack);
    }

    /** Holder keeps the mutable static out of the interface itself. */
    final class Holder {
        private static Source source;
        private static ItemSource items;

        private Holder() {
        }
    }
}
