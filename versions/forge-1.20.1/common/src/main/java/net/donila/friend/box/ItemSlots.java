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

    /** Holder keeps the mutable static out of the interface itself. */
    final class Holder {
        private static Source source;

        private Holder() {
        }
    }
}
