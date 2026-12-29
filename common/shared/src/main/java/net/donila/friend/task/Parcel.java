package net.donila.friend.task;

import net.donila.friend.entity.BoryaEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

public final class Parcel {
    static final int NOT_OFTEN = 20;
    static final double THING = 1.5;
    static final double YOU = 2.0;
    static final int FAILS = 3;
    static final int SEEN_TRIES = 10;
    private int sentOffIn = -1073741824;
    private int trip = -1;
    private Vec3 where;
    private int fails;
    private int seenTries;

    public void reset() {
        this.sentOffIn = -1073741824;
        this.trip = -1;
        this.where = null;
        this.fails = 0;
        this.seenTries = 0;
    }

    /**
     * Три похода к одной цели кончились, не дойдя до неё: дороги туда нет, пора браться за другое. Цель была видна
     * (toward с seen) - сдаётся только после SEEN_TRIES таких походов.
     */
    public boolean hopeless() {
        return this.fails >= FAILS || this.seenTries >= SEEN_TRIES;
    }

    public boolean go2(BoryaEntity who) {
        return this.trip >= 0 && who.trip() == this.trip && who.goalsMove() != null;
    }

    public boolean timeTo(BoryaEntity who, Vec3 goals2, double shift) {
        return who.tickCount - this.sentOffIn < 20 ? false : !this.go2(who) || this.where == null || this.where.distanceTo(goals2) > shift;
    }

    public void noteDown(BoryaEntity who) {
        this.sentOffIn = who.tickCount;
    }

    public void sentOff(BoryaEntity who, Vec3 goals2) {
        this.sentOffIn = who.tickCount;
        this.trip = who.trip();
        this.where = goals2;
    }

    public boolean toward(BoryaEntity who, BlockPos whereTo, Vec3 goals2, double shift) {
        return this.toward(who, whereTo, goals2, shift, false);
    }

    /**
     * seen - цель видна и рядом, только руке далековато (зверь в загоне за забором): не дошедший поход тогда не
     * провал, а повод подойти ещё раз. Таких попыток - до SEEN_TRIES, чтобы не стоять у забора вечно.
     */
    public boolean toward(BoryaEntity who, BlockPos whereTo, Vec3 goals2, double shift, boolean seen) {
        if (!this.timeTo(who, goals2, shift)) {
            return false;
        }

        // Прошлый поход кончился, а цель всё ещё далеко - он не дошёл.
        if (this.trip >= 0 && !this.go2(who)) {
            if (seen) {
                this.seenTries++;
            } else {
                this.fails++;
            }
        }

        boolean iWillGo = who.sendTo(whereTo);
        this.sentOff(who, goals2);
        return iWillGo;
    }

    public void towardYouDat(BoryaEntity who, BlockPos whereTo, Vec3 you, double shift) {
        if (this.timeTo(who, you, shift)) {
            if (!this.go2(who) || !who.reaim(whereTo, false)) {
                who.sendTo(whereTo);
            }

            this.sentOff(who, you);
        }
    }
}
