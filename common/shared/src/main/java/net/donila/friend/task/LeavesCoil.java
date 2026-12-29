package net.donila.friend.task;

import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.move.TrapZones;
import net.minecraft.core.BlockPos;

/**
 * Стоит без дела там, куда бьёт включённая катушка Теслы (Immersive Engineering), - выходит из её зоны. Своя работа,
 * приказ и дорога туда его не держат снаружи, а где встать рядом с игроком, решает {@link Follow}.
 */
final class LeavesCoil implements Task {
    static final int RANK = 1;
    private static final int LOOK_EVERY = 10;
    private static final int FAR = 16;
    private static final long GO_TICK = 200L;
    private static final long AGAIN = 100L;
    private BlockPos place;
    private int trip = -1;
    private long goTo;
    private long notEarly;

    @Override
    public String name() {
        return "уходит от катушки";
    }

    @Override
    public int rank() {
        return RANK;
    }

    @Override
    public boolean claims(BoryaEntity who) {
        long now = who.level().getGameTime();
        if (who.tickCount % LOOK_EVERY != 0 || now < this.notEarly || !idle(who) || !TrapZones.byCoil(who.level(), who.blockPosition())) {
            return false;
        }

        this.notEarly = now + AGAIN;
        this.place = outside(who, who.blockPosition(), 1);
        return this.place != null;
    }

    private static boolean idle(BoryaEntity who) {
        Task now = who.tasks().current();
        return (now == null || now instanceof NothingToDo || now instanceof HomeIdle || now instanceof AtEntrance)
            && !who.ordered() && !who.isSleeping() && !who.inFaint() && !who.perished() && !who.isPassenger();
    }

    /** Ближайшее к centre место, куда катушки не достают; null - в FAR блоках такого нет. */
    static BlockPos outside(BoryaEntity who, BlockPos centre, int inner) {
        return Spots.near(who.level(), Spots.of(who.level()), centre, inner, FAR, 4, 3, centre, who.getBbHeight(),
            spot -> !TrapZones.byCoil(who.level(), spot));
    }

    @Override
    public void begin(BoryaEntity who) {
        McFriend.LOGGER.info("Боря: стою у включённой катушки Теслы — отхожу, {}", this.place.toShortString());
        who.hurry(true);
        this.goTo = who.level().getGameTime() + GO_TICK;
        this.trip = who.sendTo(this.place) ? who.trip() : -1;
    }

    @Override
    public void tick(BoryaEntity who) {
    }

    @Override
    public boolean done(BoryaEntity who) {
        return this.trip != who.trip() || who.level().getGameTime() >= this.goTo;
    }

    @Override
    public void end(BoryaEntity who) {
        if (this.trip == who.trip()) {
            who.stop();
        }

        who.hurry(false);
        this.trip = -1;
    }
}
