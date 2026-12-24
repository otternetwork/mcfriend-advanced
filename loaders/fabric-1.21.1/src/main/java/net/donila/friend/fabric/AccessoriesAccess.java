package net.donila.friend.fabric;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.donila.friend.McFriend;
import net.donila.friend.platform.CurioSlot;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.Container;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * The Curios hooks of {@code Platform} on Fabric, where Curios does not exist: Accessories (wispforest), by
 * reflection, since the build has no Accessories jar. Borya's slots come from
 * {@code data/mcfriend/accessories/entity/borya.json} (ring, necklace, charm - Accessories' own slot names).
 *
 * <p>{@code AccessoriesCapability.getOptionally(entity)} gives the entity's capability, its {@code getContainers()}
 * the slot types, and each container's {@code getAccessories()} a vanilla {@code SimpleContainer}: from there on
 * plain vanilla calls. {@code AccessoriesAPI.canInsertIntoSlot(stack, SlotReference.of(entity, slot, index))} is the
 * full Accessories check (slot predicates and tags, the accessory's canEquip, the equip event). After a change the
 * container is marked changed, and Accessories calls onEquip/onUnequip and the attribute modifiers on its tick.
 * Checked against Accessories 1.1.0-beta.54+1.21.1 (Fabric).
 */
final class AccessoriesAccess {
    private static final String API = "io.wispforest.accessories.api.";
    private static boolean tried;
    private static Method capability;
    private static Method containers;
    private static Method accessories;
    private static Method markChanged;
    private static Method reference;
    private static Method canInsert;

    private AccessoriesAccess() {
    }

    private static boolean ready() {
        if (!tried) {
            tried = true;
            if (FabricLoader.getInstance().isModLoaded("accessories")) {
                try {
                    Class<?> capabilityType = Class.forName(API + "AccessoriesCapability");
                    Class<?> container = Class.forName(API + "AccessoriesContainer");
                    Class<?> slotReference = Class.forName(API + "slot.SlotReference");
                    containers = capabilityType.getMethod("getContainers");
                    accessories = container.getMethod("getAccessories");
                    markChanged = container.getMethod("markChanged");
                    reference = slotReference.getMethod("of", LivingEntity.class, String.class, int.class);
                    canInsert = Class.forName(API + "AccessoriesAPI").getMethod("canInsertIntoSlot", ItemStack.class, slotReference);
                    capability = capabilityType.getMethod("getOptionally", LivingEntity.class);
                } catch (ReflectiveOperationException | LinkageError e) {
                    capability = null;
                    McFriend.LOGGER.warn("Accessories: API не тот, что ждали ({}), украшения Бори не работают", e.toString());
                }
            }
        }

        return capability != null;
    }

    /** Containers by slot type; empty without Accessories or slots. */
    private static Map<String, Object> containers(LivingEntity who) {
        Map<String, Object> found = new LinkedHashMap<>();
        if (!ready()) {
            return found;
        }

        try {
            Object handler = ((Optional<?>) capability.invoke(null, who)).orElse(null);
            if (handler != null) {
                for (Map.Entry<?, ?> type : ((Map<?, ?>) containers.invoke(handler)).entrySet()) {
                    found.put(String.valueOf(type.getKey()), type.getValue());
                }
            }
        } catch (ReflectiveOperationException | ClassCastException e) {
            McFriend.LOGGER.warn("Accessories: не прочитал слоты {} ({})", who.getName().getString(), e.toString());
            found.clear();
        }

        return found;
    }

    private static Container stacks(Object container) throws ReflectiveOperationException {
        return (Container) accessories.invoke(container);
    }

    static List<CurioSlot> slots(LivingEntity who) {
        List<CurioSlot> all = new ArrayList<>();
        try {
            for (Map.Entry<String, Object> type : containers(who).entrySet()) {
                Container stacks = stacks(type.getValue());
                for (int i = 0; i < stacks.getContainerSize(); i++) {
                    all.add(new CurioSlot(type.getKey(), i, stacks.getItem(i)));
                }
            }
        } catch (ReflectiveOperationException | ClassCastException e) {
            McFriend.LOGGER.warn("Accessories: не прочитал слоты {} ({})", who.getName().getString(), e.toString());
            all.clear();
        }

        return all;
    }

    static boolean fits(LivingEntity who, CurioSlot slot, ItemStack stack) {
        Object container = containers(who).get(slot.type());
        if (container == null) {
            return false;
        }

        try {
            if (slot.index() >= stacks(container).getContainerSize()) {
                return false;
            }

            return (Boolean) canInsert.invoke(null, stack, reference.invoke(null, who, slot.type(), slot.index()));
        } catch (ReflectiveOperationException | RuntimeException e) {
            // another mod's canEquip written for players only: such an item is not put on
            McFriend.LOGGER.warn("Accessories: {} в {} - проверка упала ({}), не надеваю", stack.getItem(), slot.type(), e.toString());
            return false;
        }
    }

    static void set(LivingEntity who, CurioSlot slot, ItemStack stack) {
        Object container = containers(who).get(slot.type());
        if (container == null) {
            return;
        }

        try {
            Container stacks = stacks(container);
            if (slot.index() < stacks.getContainerSize()) {
                stacks.setItem(slot.index(), stack);
                markChanged.invoke(container);
            }
        } catch (ReflectiveOperationException | ClassCastException e) {
            McFriend.LOGGER.warn("Accessories: не надел {} в {} ({})", stack.getItem(), slot.type(), e.toString());
        }
    }
}
