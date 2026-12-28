package net.donila.friend.task;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.donila.friend.McFriend;
import net.donila.friend.drop.Drops;
import net.donila.friend.drop.Toss;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.module.FriendModules;
import net.donila.friend.platform.CurioSlot;
import net.donila.friend.platform.Platform;
import net.donila.friend.wheel.Wheel;
import net.donila.friend.wheel.WheelShow;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

// Украшения Curios, которые Боре дарят (1.21.1: Curios 9 на NeoForge, Accessories на Fabric - через его слой Curios;
// на Forge 1.21.1 ни того, ни другого, и Platform.curios там пуст). Слоты ему даёт data/mcfriend/curios/entities/borya.json
// (кольцо, ожерелье, талисман), проверку «подходит ли вещь в слот» делает сам Curios. Подарок, который подходит в его
// свободный слот, он сразу надевает. Все такие слоты заняты - отдаёт подарок обратно, а надетое не трогает: что
// надето, то и носит, пока не попросят снять. Проклятое (несъёмность, исчезновение) и вещи из тега mcfriend:never_wears
// не надевает и тоже отдаёт. Снять: в колесе «Сними украшения», любой игрок рядом - всё надетое летит ему под ноги.
// По-настоящему умер - Curios сам роняет надетое, как у игрока. Выключатель curiosGifts (снять можно и без него).
public final class Jewellery {
    public static final String ID = "curiosGifts";
    public static final String TAKE_OFF = "украшения_сними";
    /** Что на нём ведёт себя странно: кольцо фамильяра игрока, амулет телепорта (без силы Края сбрасывает себя). */
    private static final TagKey<Item> NEVER_WEARS = TagKey.create(Registries.ITEM, McFriend.id("never_wears"));
    private static final String[] PUT_ON = new String[]{
        "Это мне? Блестит! Чур, не отбирать.",
        "Ух ты, красота! Буду носить.",
        "Спасибо! Теперь я нарядный.",
        "Надел. Ну как, идёт мне?"
    };
    private static final String[] NO_ROOM = new String[]{
        "Мне это уже некуда надеть. Держи обратно.",
        "Всё занято, больше не налезет. Забери."
    };
    private static final String[] REFUSES = new String[]{
        "Не, такое я носить не буду. Держи.",
        "Что-то с этой штукой не так. Забери лучше."
    };
    private static final String[] TOOK_OFF = new String[]{
        "Ладно, снимаю. Держи.",
        "Вот, забирай. Хорошо было поносить."
    };

    private Jewellery() {
    }

    public static void register() {
        FriendModules.define(ID, "true");
    }

    private static boolean on() {
        return FriendModules.option(ID, true);
    }

    /** Игрок дал вещь, она уже в мешке. Украшение для его слотов - надевает или отдаёт; остальное не трогает. */
    public static void pickedUp(BoryaEntity who, Drops.Taken taken) {
        Player from = taken.from();
        if (from == null || !on()) {
            return;
        }

        ItemStack one = taken.what().copyWithCount(1);
        if (!fits(who, one)) {
            return;
        }

        for (int i = 0; i < taken.what().getCount(); i++) {
            putOn(who, one, from, () -> Toss.take(who.bag(), one, 1));
        }
    }

    /** Подарок - украшение для его слотов, и надевать подаренное включено. */
    public static boolean forHim(BoryaEntity who, ItemStack gift) {
        return on() && fits(who, gift.copyWithCount(1));
    }

    /**
     * Мешок забит, а игрок кинул украшение для его слотов ({@link #forHim}): оно уйдёт в слот Curios или обратно
     * дарителю, в мешке не останется - значит, и место в мешке ради него не делают. Надевает или отдаёт прямо с земли,
     * по одной штуке. Ответ - что надел (пусто, если отдал обратно).
     */
    public static ItemStack fromGround(BoryaEntity who, ItemEntity lying, Player from) {
        ItemStack one = lying.getItem().copyWithCount(1);
        return putOn(who, one, from, () -> takeOne(who, lying));
    }

    private static ItemStack takeOne(BoryaEntity who, ItemEntity lying) {
        who.take(lying, 1);
        Drops.pop(who);
        ItemStack one = lying.getItem().split(1);
        if (lying.getItem().isEmpty()) {
            lying.discard();
        } else {
            lying.setItem(lying.getItem().copy());
        }

        return one;
    }

    private static boolean fits(BoryaEntity who, ItemStack one) {
        for (CurioSlot slot : Platform.get().curios(who)) {
            if (Platform.get().curioFits(who, slot, one)) {
                return true;
            }
        }

        return false;
    }

    /** source отдаёт одну такую вещь оттуда, где она лежит (мешок или земля). Ответ - что надел, пусто - не надел. */
    private static ItemStack putOn(BoryaEntity who, ItemStack one, Player from, Supplier<ItemStack> source) {
        // 1.21: проклятия - эффекты чар (несъёмность - prevent_armor_change, исчезновение - prevent_equipment_drop)
        if (one.is(NEVER_WEARS)
            || EnchantmentHelper.has(one, EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE)
            || EnchantmentHelper.has(one, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP)) {
            handBack(who, one, from, REFUSES, "не надену", source);
            return ItemStack.EMPTY;
        }

        CurioSlot free = null;
        for (CurioSlot slot : Platform.get().curios(who)) {
            if (slot.stack().isEmpty() && Platform.get().curioFits(who, slot, one)) {
                free = slot;
                break;
            }
        }

        if (free == null) {
            handBack(who, one, from, NO_ROOM, "некуда надеть", source);
            return ItemStack.EMPTY;
        }

        ItemStack worn = source.get();
        if (worn.isEmpty()) {
            McFriend.LOGGER.info("Боря: украшение {} — уже нет, не надел", one.getHoverName().getString());
            return ItemStack.EMPTY;
        }

        Platform.get().setCurio(who, free, worn);
        who.eyes().lookedAround2(from.getEyePosition(), 30);
        who.bubble().say2(PUT_ON[who.getRandom().nextInt(PUT_ON.length)]);
        McFriend.LOGGER.info(
            "Боря: украшение {} от {} — надел в слот {} #{}",
            worn.getHoverName().getString(), from.getName().getString(), free.type(), free.index()
        );
        return worn;
    }

    private static void handBack(BoryaEntity who, ItemStack one, Player from, String[] lines, String why, Supplier<ItemStack> source) {
        ItemStack back = source.get();
        if (back.isEmpty()) {
            return;
        }

        who.eyes().lookedAround2(from.getEyePosition(), 30);
        Toss.underFeet(who, back, from.position());
        who.bubble().say2(lines[who.getRandom().nextInt(lines.length)]);
        McFriend.LOGGER.info(
            "Боря: украшение {} от {} — {}, отдал обратно", back.getHoverName().getString(), from.getName().getString(), why
        );
    }

    /** Что на нём надето, по слотам Curios; пусто без Curios. */
    public static List<ItemStack> worn(BoryaEntity who) {
        List<ItemStack> worn = new ArrayList<>();
        for (CurioSlot slot : Platform.get().curios(who)) {
            if (!slot.stack().isEmpty()) {
                worn.add(slot.stack());
            }
        }

        return worn;
    }

    public static void wheel(ServerPlayer player, BoryaEntity borya, List<WheelShow.Answer> answer, String wait) {
        if (worn(borya).isEmpty()) {
            return;
        }

        String cannot = borya.inFaint()
            ? "Боря в обмороке"
            : (borya.isSleeping() ? "Боря спит" : (player.distanceTo(borya) > Wheel.HAND ? "Подойди к нему" : wait));
        answer.add(new WheelShow.Answer(TAKE_OFF, "Сними украшения", cannot.isEmpty(), cannot, Wheel.INTERACTION));
    }

    /** Колесо «Сними украшения»: всё надетое - под ноги тому, кто попросил. */
    public static boolean takeOff(BoryaEntity who, Player to) {
        int off = 0;
        for (CurioSlot slot : Platform.get().curios(who)) {
            if (!slot.stack().isEmpty()) {
                ItemStack thing = slot.stack().copy();
                Platform.get().setCurio(who, slot, ItemStack.EMPTY);
                Toss.underFeet(who, thing, to.position());
                off++;
            }
        }

        if (off > 0) {
            who.eyes().lookedAround2(to.getEyePosition(), 30);
            who.bubble().say2(TOOK_OFF[who.getRandom().nextInt(TOOK_OFF.length)]);
        }

        McFriend.LOGGER.info("Боря: колесо — «Сними украшения», снял {} шт. для {}", off, to.getName().getString());
        return true;
    }
}
