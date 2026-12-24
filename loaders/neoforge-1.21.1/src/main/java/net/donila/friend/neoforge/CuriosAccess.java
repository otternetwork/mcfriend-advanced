package net.donila.friend.neoforge;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.donila.friend.McFriend;
import net.donila.friend.platform.CurioSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

/**
 * Curios slots of an entity through the Curios API, by reflection: the build has no Curios jar.
 *
 * <p>{@code CuriosApi.getCuriosInventory(entity)} gives an {@code Optional} of the entity's
 * {@code ICuriosItemHandler} (Curios 9 has no {@code LazyOptional} any more), its {@code getCurios()} the slot
 * types, and each type's {@code getStacks()} an {@code IDynamicStackHandler}, which is a NeoForge
 * {@code IItemHandlerModifiable}: from there on plain NeoForge calls. Its {@code isItemValid} is the full Curios
 * check (CurioCanEquipEvent, slot validators and tags, the item's canEquip). Curios itself notices the changed stack
 * on the wearer's next tick and calls onEquip/onUnequip and the attribute modifiers, the same as for a player.
 * Checked against Curios 9.6.1 (NeoForge 1.21.1).
 */
final class CuriosAccess {
    private static boolean tried;
    private static Method inventory;
    private static Method curios;
    private static Method stacks;

    private CuriosAccess() {
    }

    private static boolean ready() {
        if (!tried) {
            tried = true;
            if (ModList.get().isLoaded("curios")) {
                String api = "top.theillusivec4.curios.api.";
                try {
                    curios = Class.forName(api + "type.capability.ICuriosItemHandler").getMethod("getCurios");
                    stacks = Class.forName(api + "type.inventory.ICurioStacksHandler").getMethod("getStacks");
                    inventory = Class.forName(api + "CuriosApi").getMethod("getCuriosInventory", LivingEntity.class);
                } catch (ReflectiveOperationException | LinkageError e) {
                    inventory = null;
                    McFriend.LOGGER.warn("Curios: API не тот, что ждали ({}), украшения Бори не работают", e.toString());
                }
            }
        }

        return inventory != null;
    }

    /** Slot handlers by slot type, in Curios' order; empty without Curios or slots. */
    private static Map<String, IItemHandlerModifiable> handlers(LivingEntity who) {
        Map<String, IItemHandlerModifiable> found = new LinkedHashMap<>();
        if (!ready()) {
            return found;
        }

        try {
            Object handler = ((Optional<?>) inventory.invoke(null, who)).orElse(null);
            if (handler == null) {
                return found;
            }

            for (Map.Entry<?, ?> type : ((Map<?, ?>) curios.invoke(handler)).entrySet()) {
                if (stacks.invoke(type.getValue()) instanceof IItemHandlerModifiable slots) {
                    found.put(String.valueOf(type.getKey()), slots);
                }
            }
        } catch (ReflectiveOperationException | ClassCastException e) {
            McFriend.LOGGER.warn("Curios: не прочитал слоты {} ({})", who.getName().getString(), e.toString());
            found.clear();
        }

        return found;
    }

    static List<CurioSlot> slots(LivingEntity who) {
        List<CurioSlot> all = new ArrayList<>();
        for (Map.Entry<String, IItemHandlerModifiable> type : handlers(who).entrySet()) {
            for (int i = 0; i < type.getValue().getSlots(); i++) {
                all.add(new CurioSlot(type.getKey(), i, type.getValue().getStackInSlot(i)));
            }
        }

        return all;
    }

    static boolean fits(LivingEntity who, CurioSlot slot, ItemStack stack) {
        IItemHandlerModifiable slots = handlers(who).get(slot.type());
        if (slots == null || slot.index() >= slots.getSlots()) {
            return false;
        }

        try {
            return slots.isItemValid(slot.index(), stack);
        } catch (RuntimeException e) {
            // another mod's canEquip written for players only: such an item is not put on
            McFriend.LOGGER.warn("Curios: {} в {} - проверка упала ({}), не надеваю", stack.getItem(), slot.type(), e.toString());
            return false;
        }
    }

    static void set(LivingEntity who, CurioSlot slot, ItemStack stack) {
        IItemHandlerModifiable slots = handlers(who).get(slot.type());
        if (slots != null && slot.index() < slots.getSlots()) {
            slots.setStackInSlot(slot.index(), stack);
        }
    }
}
