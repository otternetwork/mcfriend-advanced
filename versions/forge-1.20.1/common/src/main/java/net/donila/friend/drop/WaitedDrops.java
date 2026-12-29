package net.donila.friend.drop;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.Predicate;
import net.donila.friend.module.FriendModules;
import net.donila.friend.platform.Platform;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;

// Вещи, которых Боря ждёт (BoryaEntity.wanted: брёвна срубленного дерева, добыча охоты, ягоды, саженцы,
// обороненная руда, «обратно»), магниты не тянут, пока он ждёт. Метка - ключ PreventRemoteMovement в постоянных
// данных предмета (соглашение Forge и NeoForge; магнит Sophisticated Core смотрит только его наличие -
// MagnetUpgradeWrapper.canNotPickup, и у игрока, и у поставленного рюкзака; блоковый магнит пропустит ещё
// AllowMachineRemoteMovement, его мы не ставим). Ждать перестал (желание кончилось, отменено, предмет уже не
// подходит) - метку снимаем. Свою метку узнаём по своему ключу mcfriend:waited; чужую PreventRemoteMovement не
// трогаем и не снимаем. Ничего не сохраняем: после перезапуска желаний нет, и предмет с нашим ключом рядом с
// Борей очищается при первом осмотре; дальний исчезнет сам, когда истекут 5 минут жизни предмета.
// Выключатель drops.noMagnets=false в mcfriend-server.properties: не метить, уже помеченное - снять.
// На Fabric постоянных данных у сущности нет (Platform.persistentData - null), и метить нечем: там ничего не делаем.
public final class WaitedDrops {
    public static final String OPTION = "drops.noMagnets";
    static final String PREVENT = "PreventRemoteMovement";
    static final String OURS = "mcfriend:waited";
    static final double AROUND = 16.0;
    static final double AROUND_HEIGHT = 8.0;
    static final int LOOK_EVERY = 10;
    private final List<ItemEntity> marked = new ArrayList<>();
    private int sinceLooked;

    public static void register() {
        FriendModules.define(OPTION, "true");
    }

    // waiting - ждёт ли он сейчас хоть что-то (иначе только снимаем метки), waited - ждёт ли этот предмет.
    public void tick(LivingEntity who, boolean waiting, Predicate<ItemEntity> waited) {
        if (!(who.level() instanceof ServerLevel world3) || ++this.sinceLooked < LOOK_EVERY) {
            return;
        }

        this.sinceLooked = 0;
        boolean on = FriendModules.option(OPTION, true);
        Iterator<ItemEntity> each = this.marked.iterator();
        while (each.hasNext()) {
            ItemEntity lying = each.next();
            if (!lying.isAlive()) {
                each.remove();
            } else if (!on || !waiting || !waited.test(lying)) {
                unmark(lying);
                each.remove();
            }
        }

        for (ItemEntity lying : world3.getEntitiesOfClass(ItemEntity.class,
            who.getBoundingBox().inflate(AROUND, AROUND_HEIGHT, AROUND), ItemEntity::isAlive)) {
            if (this.marked.contains(lying)) {
                continue;
            }

            CompoundTag data = Platform.get().persistentData(lying);
            if (data == null) {
                // Fabric: nothing is ever marked, so the list above stays empty too.
                return;
            }

            boolean ours = data.getBoolean(OURS);
            if (on && waiting && (ours || !data.contains(PREVENT)) && waited.test(lying)) {
                data.putBoolean(PREVENT, true);
                data.putBoolean(OURS, true);
                this.marked.add(lying);
            } else if (ours) {
                unmark(lying);
            }
        }
    }

    private static void unmark(ItemEntity lying) {
        CompoundTag data = Platform.get().persistentData(lying);
        if (data.getBoolean(OURS)) {
            data.remove(PREVENT);
            data.remove(OURS);
        }
    }
}
