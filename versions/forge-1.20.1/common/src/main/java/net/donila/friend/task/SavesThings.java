package net.donila.friend.task;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;

/**
 * Бежит за вещами погибшего игрока ({@link Rescue}): сначала броня и инструменты, потом ближние; в лаву, огонь и к
 * злым мобам рядом с вещью не лезет - ждёт. Всё собрано, а хозяин недалеко - идёт к нему и отдаёт.
 * Только 1.20.1. По мотивам Velcheor137/borya_ai 7de6292 {@code task/SavesThings}.
 */
public final class SavesThings implements Task {
    static final int RANK = 12;
    /** Дальше от Бори вещь не ищет. */
    static final double FAR = 100.0;
    /** Злой моб так близко к вещи - туда страшно. */
    static final double ANGRY = 8.0;
    static final double REACH = 1.8;
    /** За одной вещью или к хозяину - не дольше 30 с. */
    static final int LONGEST = 600;
    /** Не дошёл до хозяина - снова не раньше, чем через минуту. */
    static final long VISIT_LATER = 1200L;
    private static final String[] GOING = new String[]{
        "Твои вещи! Сейчас соберу.",
        "Не бойся, вещи я соберу.",
        "Сейчас всё подберу, пока не пропало."
    };
    private final Parcel parcel = new Parcel();
    /** Вещи, до которых он не дошёл: к ним больше не бежит. */
    private final Set<UUID> skipped = new HashSet<>();
    private ItemEntity aim;
    private ServerPlayer owner;
    private int with;
    private long visitNotBefore;
    /** До этого дела Боря был без дел: собрав всё, можно сходить к хозяину. */
    private boolean free;
    private boolean ended;

    @Override
    public String name() {
        return "спасает твои вещи";
    }

    @Override
    public String doing() {
        return this.aim != null ? "собирает вещи погибшего" : (this.owner != null ? "несёт вещи " + this.owner.getGameProfile().getName() : "");
    }

    @Override
    public int rank() {
        return RANK;
    }

    @Override
    public boolean claims(BoryaEntity who) {
        if (who.tasks().current() == this) {
            return !this.ended;
        }

        if (!(who.level() instanceof ServerLevel level) || who.isSleeping() || who.inFaint() || who.perished() || who.ordered() || targeted(who)) {
            return false;
        }

        this.free = who.tasks().withoutDoes();
        this.choose(who, level, this.free);
        return this.aim != null || this.owner != null;
    }

    /** Злой моб нацелился на Борю: за вещами не бежит, пока не отстанет (иначе дело и «враг атакует» скачут). */
    private static boolean targeted(BoryaEntity who) {
        return who.enemy().aim(who) != null;
    }

    /** Боря идёт за вещами погибшего или несёт их хозяину: просто заметить злого вдали - не повод бросать. */
    static boolean walking(BoryaEntity who) {
        return who.tasks().current() instanceof SavesThings task && !task.ended && (task.aim != null || task.owner != null);
    }

    // Следующая вещь, а всё собрано - хозяин, к которому сходить (free - Боря без других дел).
    private void choose(BoryaEntity who, ServerLevel level, boolean free) {
        Rescue rescue = who.life().rescue();
        this.aim = rescue.anyLying() ? this.next(who, level, rescue) : null;
        this.owner = this.aim == null && level.getGameTime() >= this.visitNotBefore && free ? rescue.toVisit(who, level) : null;
    }

    /**
     * Та вещь кончилась (поднял, пропала, не дошёл): в том же деле - следующая или хозяин. Между вещами дело не
     * кончается, и «ходить за мной» не влезает на тик. К хозяину - только если до вещей Боря был без дел.
     */
    private void onward(BoryaEntity who, ServerLevel level) {
        if (targeted(who) || who.ordered()) {
            this.ended = true;
            return;
        }

        this.choose(who, level, this.free);
        this.with = who.tickCount;
        this.parcel.reset();
        who.hurry(this.aim != null);
        this.ended = this.aim == null && this.owner == null;
    }

    /** Ближняя безопасная вещь, броня и инструменты - первыми. */
    private ItemEntity next(BoryaEntity who, ServerLevel level, Rescue rescue) {
        ItemEntity best = null;
        for (ItemEntity item : rescue.lyingThere(level)) {
            if (this.skipped.contains(item.getUUID()) || item.distanceTo(who) > FAR || !safe(level, item)) {
                continue;
            }

            if (best == null || better(who, item, best)) {
                best = item;
            }
        }

        return best;
    }

    private static boolean better(BoryaEntity who, ItemEntity item, ItemEntity than) {
        boolean worn = item.getItem().isDamageableItem();
        boolean wornThan = than.getItem().isDamageableItem();
        return worn != wornThan ? worn : who.distanceToSqr(item) < who.distanceToSqr(than);
    }

    private static boolean safe(ServerLevel level, ItemEntity item) {
        if (item.isOnFire() || item.getY() < level.getMinBuildHeight()) {
            return false;
        }

        for (BlockPos near : BlockPos.betweenClosed(item.blockPosition().offset(-1, -1, -1), item.blockPosition().offset(1, 1, 1))) {
            if (level.getFluidState(near).is(FluidTags.LAVA)) {
                return false;
            }
        }

        return level.getEntitiesOfClass(Mob.class, item.getBoundingBox().inflate(ANGRY), mob -> mob.isAlive() && mob instanceof Enemy).isEmpty();
    }

    @Override
    public void begin(BoryaEntity who) {
        this.ended = false;
        this.with = who.tickCount;
        this.parcel.reset();
        if (this.aim != null) {
            who.hurry(true);
            if (who.life().rescue().firstGoing(this.aim)) {
                who.bubble().say2(GOING[who.getRandom().nextInt(GOING.length)]);
            }
        }
    }

    @Override
    public void tick(BoryaEntity who) {
        if (this.ended || !(who.level() instanceof ServerLevel level)) {
            return;
        }

        if (this.aim != null) {
            this.fetch(who, level);
        } else if (this.owner != null) {
            this.bring(who, level);
        } else {
            this.ended = true;
        }
    }

    private void fetch(BoryaEntity who, ServerLevel level) {
        Rescue rescue = who.life().rescue();
        if (!this.aim.isAlive() || !rescue.waits(this.aim)) {
            this.onward(who, level);
        } else if (who.distanceTo(this.aim) <= REACH) {
            who.stop();
            if (rescue.take(who, this.aim)) {
                who.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                level.playSound(null, who.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.4F, 1.4F);
            }

            this.onward(who, level);
        } else if (this.parcel.hopeless() || who.tickCount - this.with > LONGEST) {
            McFriend.LOGGER.info("Боря: до вещи погибшего {} не дошёл - оставляю", this.aim.getItem().getHoverName().getString());
            this.skipped.add(this.aim.getUUID());
            this.onward(who, level);
        } else if (who.tickCount % 20 == 0 && (!safe(level, this.aim) || targeted(who))) {
            this.onward(who, level);
        } else {
            this.parcel.toward(who, this.aim.blockPosition(), this.aim.position(), 1.0);
        }
    }

    private void bring(BoryaEntity who, ServerLevel level) {
        if (!this.owner.isAlive() || this.owner.isRemoved() || this.owner.level() != level) {
            this.ended = true;
        } else if (who.distanceTo(this.owner) <= Rescue.GIVES - 0.5) {
            who.stop();
            who.life().rescue().give(who, this.owner);
            this.ended = true;
        } else if (who.tickCount - this.with > LONGEST) {
            McFriend.LOGGER.info("Боря: не дошёл до {} отдать вещи - отдам при встрече", this.owner.getGameProfile().getName());
            this.visitNotBefore = level.getGameTime() + VISIT_LATER;
            this.ended = true;
        } else if (this.parcel.timeTo(who, this.owner.position(), 2.0)) {
            BlockPos toward = Spots.near(level, Spots.of(level), this.owner.blockPosition(), 1, 2, 2, 2, who.blockPosition(), who.getBbHeight());
            this.parcel.towardYouDat(who, toward != null ? toward : this.owner.blockPosition(), this.owner.position(), 2.0);
        }
    }

    @Override
    public void end(BoryaEntity who) {
        if (this.parcel.go2(who)) {
            who.stop();
        }

        who.hurry(false);
        this.aim = null;
        this.owner = null;
    }

    @Override
    public boolean done(BoryaEntity who) {
        return this.ended || this.aim == null && this.owner == null;
    }
}
