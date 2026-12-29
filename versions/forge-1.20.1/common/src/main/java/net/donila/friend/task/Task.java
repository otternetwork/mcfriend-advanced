package net.donila.friend.task;

import net.donila.friend.entity.BoryaEntity;

public interface Task {
    String name();

    int rank();

    boolean claims(BoryaEntity var1);

    void begin(BoryaEntity var1);

    void tick(BoryaEntity var1);

    void end(BoryaEntity var1);

    boolean done(BoryaEntity var1);

    default String doing() {
        return "";
    }

    default String fromWhere() {
        return null;
    }

    /** Блок, над которым это дело сейчас работает (или место, вокруг которого его ищет); null - такого нет. */
    default net.minecraft.core.BlockPos workAt() {
        return null;
    }

    default boolean hold2(BoryaEntity who) {
        return false;
    }

    /** Вещь нужна этому делу (например, земля для ямы): на мост и столб по дороге её не тратить. */
    default boolean reserves(BoryaEntity who, net.minecraft.world.item.ItemStack stack) {
        return false;
    }
}
