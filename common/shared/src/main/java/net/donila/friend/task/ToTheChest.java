package net.donila.friend.task;

import java.util.function.Consumer;
import net.donila.friend.box.Box;
import net.donila.friend.box.SlotStore;
import net.donila.friend.box.Storage;
import net.donila.friend.entity.BoryaEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

final class ToTheChest {
    static final int WILL_REACH = 1200;
    static final int PAUSE = 10;
    private BlockPos chest;
    private int step2;
    private int pause;
    private int began;
    private final Parcel parcel = new Parcel();

    void began2(BoryaEntity who, BlockPos chest) {
        this.chest = chest;
        this.step2 = 0;
        this.pause = 0;
        this.began = who.tickCount;
        this.parcel.reset();
    }

    BlockPos chest() {
        return this.chest;
    }

    /** Дошёл до сундука и открыл его (или уже закрыл). */
    boolean arrived() {
        return this.step2 != 0;
    }

    ToTheChest.Result tick(ServerLevel world3, BoryaEntity who, Consumer<Container> task2) {
        return this.tick(world3, who, task2, null);
    }

    // inStore - то же дело для хранилища мода (SlotStore); без него такое хранилище не подходит, как и раньше.
    ToTheChest.Result tick(ServerLevel world3, BoryaEntity who, Consumer<Container> task2, Consumer<SlotStore> inStore) {
        if (this.chest == null) {
            return ToTheChest.Result.NOT_STEPPED_TO;
        }

        if (this.step2 == 0) {
            double dx = who.getX() - (this.chest.getX() + 0.5);
            double dz = who.getZ() - (this.chest.getZ() + 0.5);
            if (Math.hypot(dx, dz) <= 1.8 && Math.abs(who.getY() - this.chest.getY()) < 2.5) {
                this.stop(who);
                // Любое хранилище (Storage): HouseholdChests.foundChest (семена, мотыга, корм, ножницы) и Grove
                // (саженцы) выбирают по тому же правилу.
                if (Storage.container(world3, this.chest) != null
                    || inStore != null && Storage.handler(world3, this.chest) != null) {
                    Box.open(world3, this.chest);
                    Gaze.eye3(who, Vec3.atCenterOf(this.chest));
                    this.step2 = 1;
                    this.pause = 10;
                    return ToTheChest.Result.GO;
                } else {
                    return ToTheChest.Result.NOT_STEPPED_TO;
                }
            } else {
                if (who.tickCount - this.began > 1200) {
                    return ToTheChest.Result.NOT_STEPPED_TO;
                }

                this.parcel.toward(who, this.chest, Vec3.atCenterOf(this.chest), 1.5);
                return ToTheChest.Result.GO;
            }
        } else {
            Gaze.eye3(who, Vec3.atCenterOf(this.chest));
            if (this.pause > 0) {
                this.pause--;
                return ToTheChest.Result.GO;
            }

            if (this.step2 == 1) {
                Container boxN = Storage.container(world3, this.chest);
                SlotStore store = boxN == null && inStore != null ? Storage.handler(world3, this.chest) : null;
                // Что взял отсюда (семена, мотыгу, корм...), лишним вернётся сюда же (StockOrder).
                java.util.List<net.minecraft.world.item.ItemStack> before = StockOrder.snapshot(who.bag());
                if (boxN != null) {
                    task2.accept(boxN);
                    boxN.setChanged();
                    who.bag().setChanged();
                } else if (store != null) {
                    inStore.accept(store);
                    who.bag().setChanged();
                }

                StockOrder.took(who, world3, this.chest, before);

                who.swing(InteractionHand.MAIN_HAND);
                this.step2 = 2;
                this.pause = 10;
                return ToTheChest.Result.GO;
            } else {
                Box.close(world3, this.chest);
                this.step2 = 3;
                return ToTheChest.Result.READY;
            }
        }
    }

    void closes2(ServerLevel world3) {
        if (this.chest != null && (this.step2 == 1 || this.step2 == 2)) {
            Box.close(world3, this.chest);
        }

        this.step2 = 0;
    }

    void stop(BoryaEntity who) {
        if (this.parcel.go2(who)) {
            who.stop();
        }
    }

    enum Result {
        GO,
        READY,
        NOT_STEPPED_TO;
    }
}
