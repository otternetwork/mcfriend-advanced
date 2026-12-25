package net.donila.friend.task;

import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import net.donila.friend.McFriend;
import net.donila.friend.drop.Toss;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.food.Food;
import net.donila.friend.home.HomeMemory;
import net.donila.friend.skills.BoryaSkills;
import net.donila.friend.talk.PlayerLanguage;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Подарки по поводу, только с навыком «Щедрый»: каждая сотня дней вместе (пустой сервер не в счёт), новоселье (дом переехал дальше
 * {@link #MOVED} блоков) и тяжёлый бой рядом с игроком (после драки сам Боря или игрок изранен). Не чаще раза в
 * {@link #APART} дней; повод ждёт подходящей минуты {@link #WAITS} дня и забывается. Дарит одну вещь из своего мешка,
 * ничего не создаёт: цветок, саженец или мелочь (осколок аметиста, перо, соты). Еду, инструменты, броню и то, что
 * нужно нынешнему делу, не дарит; дарить нечего - не дарит. Отдаёт сам в руки, когда он без дел, спокоен и игрок
 * в {@link #NEAR} блоках на виду: в инвентарь, места нет - ждёт.
 *
 * <p>Только 1.20.1. По мотивам Velcheor137/borya_ai 7de6292 {@code life/Gifts}.
 */
public final class Gifts {
    static final long APART = 5L;
    static final long WAITS = 2L;
    static final int OFTEN = 200;
    /** Больше стольких тиков между проверками - Боря всё это время не тикал (см. countTogether). */
    static final long GAP = 2L * OFTEN;
    static final double MOVED = 24.0;
    static final double NEAR = 6.0;
    static final String SAVED = "Gifts";
    static final String DAYS = "days";
    static final String HOME = "home";
    static final String FIGHT = "fight";
    private static final String[] FOR_DAYS = new String[]{
        "Ещё сотня дней вместе! Держи, это тебе.",
        "Столько дней вместе. Это тебе, на память."
    };
    private static final String[] FOR_HOME = new String[]{
        "С новосельем! Держи, это в новый дом.",
        "Новый дом - новый подарок. Держи."
    };
    private static final String[] FOR_FIGHT = new String[]{
        "Ну и бой был. Держи, это тебе за смелость.",
        "Живы - и ладно. Это тебе."
    };
    /** Что Боря дарит, по очереди: сначала цветы, потом саженцы, потом мелочи. */
    private static final List<Predicate<ItemStack>> GIFTS = List.of(
        stack -> stack.is(ItemTags.FLOWERS),
        stack -> stack.is(ItemTags.SAPLINGS),
        stack -> stack.is(Items.AMETHYST_SHARD) || stack.is(Items.FEATHER) || stack.is(Items.HONEYCOMB)
    );
    private String reason = "";
    private UUID forWhom;
    private long since;
    private long last = -APART;
    /** Сколько сотен дней вместе уже отмечено подарком. */
    private long hundreds;
    /** Тики, прожитые вместе: Боря в загруженном мире и на сервере есть игрок; ночь, проспанная игроками, - тоже. */
    private long together;
    private long dayClockWas = -1L;
    private long gameClockWas = -1L;
    private double homeX = Double.NaN;
    private double homeZ;

    /** День вместе: пустой сервер в счёт не идёт, в отличие от дней мира ({@code /time query day}). */
    private long day() {
        return this.together / 24000L;
    }

    /**
     * Прибавляет время с прошлого раза, если на сервере кто-то есть. Считаются тики мира, прошедшие на самом деле, и
     * сверх них любой скачок часов дня вперёд до суток: так в счёт идёт ночь, пропущенная сном, но так же и
     * {@code /time add} до 24000 или {@code /time set} вперёд в пределах суток (сон тут не проверяется). Скачок назад
     * или больше суток не в счёт. Перерыв между проверками больше GAP (Боря не тикал, сервер подвис) тоже не в счёт.
     */
    private void countTogether(ServerLevel level) {
        ServerLevel overworld = level.getServer().overworld();
        long dayClock = overworld.getDayTime();
        long gameClock = overworld.getGameTime();
        boolean anybody = level.getServer().getPlayerCount() > 0;
        // Разрыв больше двух проверок - Боря не тикал: на пустом сервере мир через 300 тиков перестаёт двигать
        // сущности, или его кусок был выгружен. Это время не вместе; иначе первый игрок после пустого сервера
        // приносил бы с собой всё время, что сервер простоял пустым.
        long ticks = Math.max(0L, gameClock - this.gameClockWas);
        if (anybody && this.gameClockWas >= 0L && ticks <= GAP) {
            long slept = dayClock - this.dayClockWas - ticks;
            this.together += ticks + (slept > 0L && slept <= 24000L ? slept : 0L);
        }

        this.dayClockWas = dayClock;
        this.gameClockWas = gameClock;
    }

    private void reason(String why, UUID whom, long day) {
        if (this.reason.isEmpty() && day - this.last >= APART) {
            this.reason = why;
            this.forWhom = whom;
            this.since = day;
            McFriend.LOGGER.info("Боря: повод для подарка - {}", why);
        }
    }

    /** Драка кончилась рядом с игроком ({@code BoryaEntity.afterBrawl}): тяжёлая - повод для подарка. */
    public void afterBrawl(BoryaEntity who, Player you) {
        boolean hard = who.getHealth() <= who.getMaxHealth() * 0.6F || you.getHealth() <= you.getMaxHealth() * 0.5F;
        if (hard) {
            this.reason(FIGHT, you.getUUID(), this.day());
        }
    }

    void tick(BoryaEntity who, ServerLevel level) {
        if (who.tickCount % OFTEN != 0) {
            return;
        }

        this.countTogether(level);
        long day = this.day();
        if (day / 100L > this.hundreds) {
            this.hundreds = day / 100L;
            this.reason(DAYS, null, day);
        }

        // Только главный дом: home() у времянки возвращает её, и «Нет, это времянка» выглядело бы переездом.
        HomeMemory.Home home = who.home().primaryHome();
        if (home != null && (Double.isNaN(this.homeX) || Math.hypot(home.x() - this.homeX, home.z() - this.homeZ) > MOVED)) {
            if (!Double.isNaN(this.homeX)) {
                this.reason(HOME, null, day);
            }

            this.homeX = home.x();
            this.homeZ = home.z();
        }

        if (!this.reason.isEmpty() && day - this.since > WAITS) {
            McFriend.LOGGER.info("Боря: повод для подарка «{}» прошёл", this.reason);
            this.reason = "";
            this.forWhom = null;
        }

        if (this.reason.isEmpty() || !BoryaSkills.generous() || !calm(who)) {
            return;
        }

        ServerPlayer you = this.receiver(who, level);
        ItemStack gift = you == null ? ItemStack.EMPTY : choose(who);
        if (!gift.isEmpty() && fits(you, gift)) {
            this.give(who, you, gift, day);
        }
    }

    private static boolean calm(BoryaEntity who) {
        return who.tasks().withoutDoes() && !who.isSleeping() && !who.inFaint() && !who.perished() && !who.angry()
            && !who.enemy().alert() && !who.bubble().say() && !who.isPassenger();
    }

    /** Кому дарить: тому, с кем дрался, если он рядом, иначе ближнему игроку рядом; Боря должен его видеть. */
    private ServerPlayer receiver(BoryaEntity who, ServerLevel level) {
        ServerPlayer you = this.forWhom == null ? null : level.getServer().getPlayerList().getPlayer(this.forWhom);
        if (you == null || you.level() != level || you.distanceTo(who) > NEAR) {
            you = null;
            for (ServerPlayer near : level.players()) {
                if (near.distanceTo(who) <= NEAR && (you == null || near.distanceTo(who) < you.distanceTo(who))) {
                    you = near;
                }
            }
        }

        return you != null && you.isAlive() && !you.isSpectator() && who.hasLineOfSight(you) ? you : null;
    }

    /** Одна вещь из открытых ячеек мешка, по порядку {@link #GIFTS}; ничего - пусто. */
    private static ItemStack choose(BoryaEntity who) {
        Container bag = who.bag();
        int slots = Math.min(BoryaSkills.bagSlots(), bag.getContainerSize());
        Task task = who.tasks().current();
        for (Predicate<ItemStack> kind : GIFTS) {
            for (int slot = 0; slot < slots; slot++) {
                ItemStack stack = bag.getItem(slot);
                if (!stack.isEmpty() && !stack.isDamageableItem() && !Food.edible(stack) && kind.test(stack)
                    && (task == null || !task.reserves(who, stack))) {
                    return stack;
                }
            }
        }

        return ItemStack.EMPTY;
    }

    private static boolean fits(ServerPlayer you, ItemStack gift) {
        ItemStack one = gift.copyWithCount(1);
        return you.getInventory().getFreeSlot() >= 0 || you.getInventory().getSlotWithRemainingSpace(one) >= 0;
    }

    private void give(BoryaEntity who, ServerPlayer you, ItemStack gift, long day) {
        ItemStack one = Toss.take(who.bag(), gift, 1);
        if (one.isEmpty()) {
            return;
        }

        String name = one.getHoverName().getString();
        Component shown = one.getHoverName();
        you.getInventory().add(one);
        if (!one.isEmpty()) {
            // Место кончилось между проверкой и передачей: вещь остаётся у Бори.
            ItemStack back = who.stow(one);
            if (!back.isEmpty()) {
                who.spawnAtLocation(back);
            }

            return;
        }

        String[] lines = FIGHT.equals(this.reason) ? FOR_FIGHT : (HOME.equals(this.reason) ? FOR_HOME : FOR_DAYS);
        McFriend.LOGGER.info("Боря: подарил {} {} - повод «{}»", new Object[]{you.getGameProfile().getName(), name, this.reason});
        this.reason = "";
        this.forWhom = null;
        this.last = day;
        Gaze.at(who, you.getEyePosition());
        who.swing(InteractionHand.MAIN_HAND);
        who.bubble().say2(lines[who.getRandom().nextInt(lines.length)]);
        you.sendSystemMessage(Component.literal(PlayerLanguage.tr(you, "Боря подарил тебе:") + " ").append(shown));
    }

    void save(CompoundTag tag) {
        CompoundTag gifts = new CompoundTag();
        gifts.putString("Reason", this.reason);
        if (this.forWhom != null) {
            gifts.putUUID("ForWhom", this.forWhom);
        }

        gifts.putLong("Since", this.since);
        gifts.putLong("Last", this.last);
        gifts.putLong("Hundreds", this.hundreds);
        gifts.putLong("Together", this.together);
        if (!Double.isNaN(this.homeX)) {
            gifts.putDouble("HomeX", this.homeX);
            gifts.putDouble("HomeZ", this.homeZ);
        }

        tag.put(SAVED, gifts);
    }

    void load(CompoundTag tag) {
        CompoundTag gifts = tag.getCompound(SAVED);
        this.reason = gifts.getString("Reason");
        this.forWhom = gifts.hasUUID("ForWhom") ? gifts.getUUID("ForWhom") : null;
        this.since = gifts.getLong("Since");
        this.last = gifts.contains("Last") ? gifts.getLong("Last") : -APART;
        this.hundreds = gifts.getLong("Hundreds");
        this.together = gifts.getLong("Together");
        this.dayClockWas = -1L;
        this.gameClockWas = -1L;
        this.homeX = gifts.contains("HomeX") ? gifts.getDouble("HomeX") : Double.NaN;
        this.homeZ = gifts.getDouble("HomeZ");
    }
}
