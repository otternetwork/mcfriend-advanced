package net.donila.friend.task;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.UUID;
import net.donila.friend.McFriend;
import net.donila.friend.drop.Toss;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.Remark;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

public final class OreForYou implements Task {
    static final int RANK = 12;
    static final double NEAREST = 2.5;
    static final int LONG = 300;
    static final long REQUEST_WORD_ALIVE = 600L;
    private Player you;
    private int with;
    private final Parcel parcel = new Parcel();
    private int trip = -1;
    private boolean ended;

    @Override
    public String name() {
        return "отдаёт свою руду";
    }

    @Override
    public String doing() {
        return "несёт тебе свою руду";
    }

    @Override
    public int rank() {
        return 12;
    }

    @Override
    public UUID doneFor(BoryaEntity who) {
        Player to = who.tasks().current() == this && this.you != null ? this.you : who.pickaxe().oreYouDat(who);
        return to == null ? null : to.getUUID();
    }

    @Override
    public boolean claims(BoryaEntity who) {
        if (who.tasks().current() == this) {
            return !this.ended;
        }

        Pickaxe toward = who.pickaxe();
        return toward.oreYouDatIn >= 0L && who.level().getGameTime() - toward.oreYouDatIn <= 600L && !who.isSleeping() && !who.inFaint() && toward.oreYouDat(who) != null;
    }

    @Override
    public void begin(BoryaEntity who) {
        this.you = who.pickaxe().oreYouDat(who);
        this.with = who.tickCount;
        this.parcel.reset();
        this.trip = -1;
        this.ended = this.you == null || gives(who).isEmpty();
        who.pickaxe().oreYouDatIn = -1L;
        if (!this.ended) {
            McFriend.LOGGER.info("Боря: «Отдай мне руду» — несу тебе свою руду: {}", gives(who));
        }
    }

    // Руда похода без находок: находки (MiningFinds) идут в сундук дома (OreIntoChest), так и сказано в итоге похода
    // (JobReport.trip).
    private static Map<Item, Integer> gives(BoryaEntity who) {
        Map<Item, Integer> ore = new LinkedHashMap<>(who.pickaxe().own2(who));
        for (Item find : MiningFinds.ITEMS) {
            ore.remove(find);
        }

        return ore;
    }

    @Override
    public void tick(BoryaEntity who) {
        if (!this.ended && this.you != null) {
            boolean longName = who.tickCount - this.with > 300;
            if (!(who.distanceTo(this.you) <= 2.5) && (!longName || !(who.distanceTo(this.you) <= 5.0))) {
                if (longName) {
                    McFriend.LOGGER.info("Боря: «Отдай мне руду» — до тебя не дошёл, руда пока у меня");
                    this.ended = true;
                } else {
                    if (this.parcel.timeTo(who, this.you.position(), 2.0)) {
                        BlockPos toward = Spots.near(who.level(), Spots.of(who.level()), this.you.blockPosition(), 1, 2, 2, 2, who.blockPosition(), who.getBbHeight());
                        this.parcel.towardYouDat(who, toward != null ? toward : this.you.blockPosition(), this.you.position(), 2.0);
                        this.trip = who.trip();
                    }
                }
            } else {
                who.stop();
                Gaze.at(who, this.you.getEyePosition());
                this.threw2(who);
                this.ended = true;
            }
        }
    }

    private void threw2(BoryaEntity who) {
        Pickaxe toward = who.pickaxe();
        int threw = 0;
        Map<Item, Integer> GIVES = gives(who);
        int oneself = IronThings.leftBehindOneself(who, GIVES);

        for (Entry<Item, Integer> e : GIVES.entrySet()) {
            int remained = e.getValue();

            while (remained > 0) {
                ItemStack take = Toss.take(who.bag(), new ItemStack((ItemLike)e.getKey()), Math.min(remained, e.getKey().getDefaultMaxStackSize()));
                if (take.isEmpty()) {
                    break;
                }

                int given = HandOver.underFeet(who, take, this.you);
                remained -= given;
                threw += given;
                toward.fromGave(e.getKey(), given);
                if (given < take.getCount()) {
                    // Не влезло: остаток снова в мешке.
                    break;
                }
            }
        }

        if (threw > 0) {
            Remark.say2(who, Lines.MINE_FROM_GAVE_ORE, null);
        }

        if (oneself > 0) {
            Remark.say2(who, Lines.MINE_LEFT_BEHIND_ONESELF, null);
        }

        McFriend.LOGGER.info("Боря: «Отдай мне руду» — кинул тебе {} шт., себе оставил {}", threw, oneself);
    }

    @Override
    public boolean done(BoryaEntity who) {
        return this.ended || this.you == null || !this.you.isAlive();
    }

    @Override
    public void end(BoryaEntity who) {
        if (this.trip >= 0 && who.trip() == this.trip) {
            who.stop();
        }

        Gaze.release2(who, this.you != null ? this.you.getEyePosition() : null);
        this.you = null;
        this.trip = -1;
    }

    public static void pressed(BoryaEntity who, Player you) {
        if (who.level() instanceof ServerLevel world3) {
            who.pickaxe().oreYouDatIn = world3.getGameTime();
            who.pickaxe().oreYouDatWhomDat = you.getUUID();
        }
    }
}
