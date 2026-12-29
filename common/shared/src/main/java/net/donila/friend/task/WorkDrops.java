package net.donila.friend.task;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.module.dynamictrees.DynamicTreesModule;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

// Подбор после работы: срубил дерево или докопал жилу - обходит место и поднимает разлетевшиеся вещи.
// Только вещи от его работы: в рамке места, нужного вида (what), появились после начала работы и ничьи - брошенное
// игроком (и самим Борей, Toss) имеет хозяина и не трогается. Рамка и время ограничены: не дольше LONG тиков,
// к одной вещи не дольше TARGET; не дошёл - вещь пропускает. Ничего не сохраняет.
// По мотивам MrGlany/myfriend-Borya-reborn task/TreeDropSweep, MiningDropSweep, NearbyDropPickup (код DoNila).
final class WorkDrops {
    static final int LONG = 200;
    static final int TARGET = 80;
    static final int RESEND = 20;
    private AABB where;
    private Predicate<ItemStack> what;
    private long since;
    private long until;
    private ItemEntity target;
    private long targetSince;
    private int sentOffIn = -1073741824;
    private int trip = -1;
    private int picked;
    private final Set<UUID> skipped = new HashSet<>();
    // До этого тика пустая рамка ещё не конец: дерево Dynamic Trees падает сущностью, и брёвна выпадают, когда
    // оно ляжет (#323); пока падающее дерево в рамке, он ждёт и дольше (но не дольше LONG).
    private long waitUntil;
    private boolean waitFalling;

    // since - игровое время начала работы: вещи старше неё не от этой работы
    void begin(ServerLevel world3, AABB where, long since, Predicate<ItemStack> what) {
        this.begin(world3, where, since, what, 0);
    }

    // wait - сколько тиков ждать вещей в пустой рамке (больше 0 - ещё и пока в ней падает дерево Dynamic Trees)
    void begin(ServerLevel world3, AABB where, long since, Predicate<ItemStack> what, int wait) {
        this.where = where;
        this.what = what;
        this.since = since;
        this.until = world3.getGameTime() + LONG;
        this.waitUntil = world3.getGameTime() + wait;
        this.waitFalling = wait > 0;
        this.target = null;
        this.picked = 0;
        this.skipped.clear();
    }

    boolean busy() {
        return this.where != null;
    }

    // true, пока идёт за вещами: дело в этот тик больше ничего не делает
    boolean tick(BoryaEntity who, ServerLevel world3) {
        if (this.where == null) {
            return false;
        }

        long now2 = world3.getGameTime();
        if (now2 >= this.until || who.hasBagOverflow()) {
            this.stop(who, now2 >= this.until ? "время вышло" : "мешок полон");
            return false;
        }

        if (this.target != null && (!this.ours(this.target, now2) || now2 - this.targetSince > TARGET)) {
            if (this.target.isAlive()) {
                this.skipped.add(this.target.getUUID());
            }

            this.target = null;
        }

        if (this.target == null) {
            this.target = world3.getEntitiesOfClass(ItemEntity.class, this.where, lying -> this.ours(lying, now2))
                .stream()
                .min(Comparator.comparingDouble(who::distanceToSqr))
                .orElse(null);
            if (this.target == null) {
                if (now2 < this.waitUntil || this.waitFalling && DynamicTreesModule.treeFalling(world3, this.where)) {
                    return true;
                }

                this.stop(who, "больше нет");
                return false;
            }

            this.targetSince = now2;
            this.sentOffIn = -1073741824;
        }

        Gaze.eye3(who, this.target);
        if (Pickup.tookOut2(who, this.target)) {
            if (this.trip >= 0 && who.trip() == this.trip) {
                who.stop();
                this.trip = -1;
            }

            // Задержка подбора ещё не прошла - ждёт рядом
            if (!this.target.hasPickUpDelay()) {
                if (who.pull(this.target)) {
                    this.picked++;
                } else {
                    this.skipped.add(this.target.getUUID());
                }

                this.target = null;
            }
        } else if (who.tickCount - this.sentOffIn >= RESEND) {
            this.sentOffIn = who.tickCount;
            this.trip = who.sendTo(this.target.blockPosition()) ? who.trip() : -1;
        }

        return true;
    }

    void stop(BoryaEntity who, String whySo) {
        if (this.where == null) {
            return;
        }

        if (this.trip >= 0 && who.trip() == this.trip) {
            who.stop();
        }

        if (this.target != null) {
            Gaze.release2(who, this.target);
        }

        // Ничего не лежало - молчит: так кончается почти каждая жила
        if (this.picked > 0 || !this.skipped.isEmpty()) {
            McFriend.LOGGER.info("Боря: подбор после работы кончен ({}), поднял {}, пропустил {}", whySo, this.picked, this.skipped.size());
        }

        this.where = null;
        this.what = null;
        this.target = null;
        this.trip = -1;
        this.skipped.clear();
    }

    private boolean ours(ItemEntity lying, long now2) {
        return lying.isAlive()
            && lying.getOwner() == null
            && lying.getAge() <= now2 - this.since
            && this.where.contains(lying.position())
            && Pickup.lying(lying)
            && !this.skipped.contains(lying.getUUID())
            && this.what.test(lying.getItem());
    }
}
