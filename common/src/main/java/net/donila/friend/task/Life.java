package net.donila.friend.task;

import net.donila.friend.entity.BoryaEntity;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

/**
 * Своя жизнь Бори помимо дел: вещи погибшего игрока ({@link Rescue}), подарки по поводу ({@link Gifts}), записка
 * у двери, когда уходит один ({@link Signs}). Живёт в самом Боре, хранится в его NBT под своими ключами;
 * {@code BoryaEntity} зовёт отсюда тик, сохранение и загрузку.
 * По мотивам Velcheor137/borya_ai 7de6292 {@code life/Life}.
 */
public final class Life {
    private final Rescue rescue = new Rescue();
    private final Gifts gifts = new Gifts();
    private final Signs signs = new Signs();

    public Rescue rescue() {
        return this.rescue;
    }

    public Gifts gifts() {
        return this.gifts;
    }

    /** Каждый тик Бори на сервере. */
    public void tick(BoryaEntity who) {
        if (who.level() instanceof ServerLevel level) {
            this.rescue.tick(who, level);
            this.gifts.tick(who, level);
            this.signs.tick(who, level);
        }
    }

    /** Боря погиб по-настоящему (/kill, пустота): чужое, что он берёг, ложится на землю. */
    public void dropOnDeath(BoryaEntity who) {
        this.rescue.dropAll(who, "погиб");
    }

    /** Боря уходит из мира навсегда ({@link Departure}): чужое оставляет на месте. */
    public void leaves(BoryaEntity who) {
        this.rescue.dropAll(who, "ушёл навсегда");
    }

    /** Сущность Бори уходит из мира насовсем (погиб, ушёл, унесли): записка у двери больше не правда. */
    public void removed(BoryaEntity who) {
        this.signs.removed(who);
    }

    public void save(CompoundTag tag, HolderLookup.Provider registries) {
        this.rescue.save(tag, registries);
        this.gifts.save(tag);
        this.signs.save(tag);
    }

    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        this.rescue.load(tag, registries);
        this.gifts.load(tag);
        this.signs.load(tag);
    }
}
