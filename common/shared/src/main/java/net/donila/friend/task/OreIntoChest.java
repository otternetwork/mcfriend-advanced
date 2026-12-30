package net.donila.friend.task;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.IntPredicate;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;
import net.donila.friend.McFriend;
import net.donila.friend.box.Box;
import net.donila.friend.box.SlotStore;
import net.donila.friend.box.Storage;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.home.BoryaBed;
import net.donila.friend.home.HomeMemory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

public final class OreIntoChest implements Task {
    static final int RANK = 1;
    static final int LOOK_EVERY = 40;
    static final int NO_CHEST = 200;
    static final double FAR = 64.0;
    static final int WILL_REACH = 1200;
    static final int BY_CHEST = 10;
    static final int CHEST = 4;
    private BlockPos decision;
    private long lookIn = -4611686018427387904L;
    private boolean ended;
    private BlockPos chest;
    private BlockPos opens;
    private int step2;
    private long pauseTo;
    private long with;
    private int trip = -1;
    private int sentOffIn = -1073741824;
    private int chest2;
    private int placed;
    // Сундук, до которого не дошёл, и до какого тика его не брать: иначе через 10 с он шёл к нему снова, без конца.
    static final long CHEST_NO_ROAD = 6000L;
    private BlockPos chestNoRoad;
    private long chestNoRoadTo = -1L;

    @Override
    public String name() {
        return "кладёт руду в сундук";
    }

    @Override
    public String doing() {
        return this.chest == null ? "" : "сундук " + this.chest.toShortString();
    }

    @Override
    public int rank() {
        return 1;
    }

    @Override
    public boolean claims(BoryaEntity who) {
        if (who.tasks().current() == this) {
            return !this.ended;
        }

        if (Pickaxe.can() && !who.ordered() && !who.isSleeping() && !who.isInWater() && !who.inFaint() && who.level() instanceof ServerLevel world3) {
            Task now2 = who.tasks().current();
            if (now2 != null && !(now2 instanceof NothingToDo) && !(now2 instanceof HomeIdle)) {
                return false;
            }

            long t = world3.getGameTime();
            if (t - this.lookIn < 40L) {
                return this.decision != null;
            }

            this.lookIn = t;
            this.decision = null;
            if (who.home().home() != null && who.stockBlock().byOwnHome(who) && !carry(who).isEmpty()) {
                this.decision = this.reachableChest(who, world3);
                if (this.decision == null) {
                    this.lookIn = t + 200L;
                }

                return this.decision != null;
            } else {
                return false;
            }
        } else {
            return false;
        }
    }

    static Map<Item, Integer> carry(BoryaEntity who) {
        Map<Item, Integer> exists = new LinkedHashMap<>();
        Container sack = who.bag();

        for (int i = 0; i < sack.getContainerSize(); i++) {
            ItemStack s = sack.getItem(i);
            if (Underground.ore2(s)) {
                exists.merge(s.getItem(), s.getCount(), Integer::sum);
            }
        }

        exists.replaceAll((what, n) -> n - who.underGround().your(what));
        holdBack(exists, who.craftOrder().toReturn());
        IronThings.leftBehindOneself(who, exists);
        // Находки из шахты (MiningFinds) несёт в сундук вместе с рудой, но только те, что сам выкопал.
        for (Item find : MiningFinds.ITEMS) {
            int mined = who.pickaxe().own2(who, find);
            if (mined > 0) {
                exists.put(find, mined);
            }
        }

        return exists;
    }

    // Взятое или сделанное заказом на вещь (held) остаётся у него: иначе, пока заказ ждёт, он нёс бы его в сундук.
    static void holdBack(Map<Item, Integer> ore, Map<Item, Integer> held) {
        ore.replaceAll((what, n) -> n - held.getOrDefault(what, 0));
        ore.values().removeIf(n -> n <= 0);
    }

    // Хранилище дома, кроме того, до которого недавно не дошёл зря: другое подойдёт, а нет - как будто хранилища нет.
    private BlockPos reachableChest(BoryaEntity who, ServerLevel world3) {
        BlockPos noRoad = world3.getGameTime() < this.chestNoRoadTo ? this.chestNoRoad : null;
        return chest(who, world3, noRoad);
    }

    static BlockPos chest(BoryaEntity who, ServerLevel world3, BlockPos noRoad) {
        HomeMemory.Home home = who.home().home();
        if (home != null && !(Math.hypot(who.getX() - home.x(), who.getZ() - home.z()) > 88.0)) {
            Map<Item, Integer> ore = carry(who);
            if (ore.isEmpty()) {
                return null;
            }

            int cx = Mth.floor(home.x());
            int cz = Mth.floor(home.z());
            BlockPos best2 = null;
            int bestGenus = Integer.MAX_VALUE;
            double nearest = 4096.0;
            boolean marksInHome = StockOrder.marksInHome(world3, who);
            ItemStack sample = ItemStack.EMPTY;
            for (int i = 0; i < who.bag().getContainerSize() && sample.isEmpty(); i++) {
                if (ore.containsKey(who.bag().getItem(i).getItem())) {
                    sample = who.bag().getItem(i);
                }
            }

            for (BlockPos p : BlockPos.betweenClosed(cx - 24, home.lower() - 1, cz - 24, cx + 24, home.top() + 1, cz + 24)) {
                // Ловушки отсекает storage() (Storage), а Box.trapped отсёк бы и ящики модов, дающие сигнал.
                if (!p.equals(noRoad) && world3.isLoaded(p) && storage(world3, p) && BoryaBed.inHome(home, p)) {
                    double d = who.distanceToSqr(Vec3.atCenterOf(p));
                    if (!(d > 4096.0)) {
                        Container boxN = Box.at(world3, p);
                        SlotStore store = boxN == null ? Storage.handler(world3, p) : null;
                        if (boxN != null ? placeExists(who.bag(), boxN, ore) : store != null && placeExists(who, store, ore)) {
                            int genus = boxN != null ? genus(boxN, ore) : genus(store, ore);
                            // Без руды - по роду содержимого (StockOrder: слитки - тот же род, потом пустое, потом
                            // с чужим); Борины (с лапкой) - первыми.
                            if (genus == 2) {
                                StockOrder.Contents contents = boxN != null ? StockOrder.contents(boxN) : StockOrder.contents(store);
                                genus = Math.max(2, StockOrder.fit(contents, sample));
                            }

                            genus += StockOrder.notHis(world3, p, marksInHome);
                            if (genus < bestGenus || genus == bestGenus && d < nearest) {
                                best2 = p.immutable();
                                bestGenus = genus;
                                nearest = d;
                            }
                        }
                    }
                }
            }

            return best2;
        } else {
            return null;
        }
    }

    // Куда класть руду: хранилище (Storage: сундук, бочка, железный сундук...). chest() выбирает, а tick() проверяет
    // выбранное по одному правилу: раньше chest() брал и бочку, а tick() пускал только сундук, и дело кончалось,
    // ничего не положив.
    static boolean storage(ServerLevel world3, BlockPos p) {
        return Storage.is(world3, p);
    }

    static int genus(Container boxN, Map<Item, Integer> ore) {
        int genus = 2;

        for (int i = 0; i < boxN.getContainerSize(); i++) {
            ItemStack s = boxN.getItem(i);
            if (!s.isEmpty()) {
                if (ore.containsKey(s.getItem())) {
                    return 0;
                }

                if (Underground.ore2(s)) {
                    genus = 1;
                }
            }
        }

        return genus;
    }

    static int genus(SlotStore store, Map<Item, Integer> ore) {
        if (store.has(s -> ore.containsKey(s.getItem()))) {
            return 0;
        }

        return store.has(Underground::ore2) ? 1 : 2;
    }

    // В хранилище мода место смотрит сам мод (SlotStore.room) - для той руды, что Боря несёт.
    static boolean placeExists(BoryaEntity who, SlotStore store, Map<Item, Integer> ore) {
        Container sack = who.bag();

        for (int i = 0; i < sack.getContainerSize(); i++) {
            ItemStack s = sack.getItem(i);
            if (!s.isEmpty() && ore.containsKey(s.getItem()) && store.room(s) > 0) {
                return true;
            }
        }

        return false;
    }

    static boolean placeExists(Container sack, Container boxN, Map<Item, Integer> ore) {
        for (int i = 0; i < sack.getContainerSize(); i++) {
            ItemStack s = sack.getItem(i);
            if (!s.isEmpty() && ore.containsKey(s.getItem()) && Excess.roomFor(boxN, s, openFromAbove(boxN, s))) {
                return true;
            }
        }

        return false;
    }

    @Override
    public void begin(BoryaEntity who) {
        this.ended = this.decision == null;
        this.chest = this.decision;
        this.decision = null;
        this.step2 = 0;
        this.with = who.level().getGameTime();
        this.trip = -1;
        this.sentOffIn = -1073741824;
        this.chest2 = 1;
        this.placed = 0;
        if (!this.ended) {
            McFriend.LOGGER.info("Боря: дома — несу руду в сундук {}: {}", this.chest.toShortString(), carry(who));
        }
    }

    @Override
    public void tick(BoryaEntity who) {
        if (!this.ended && who.level() instanceof ServerLevel world3) {
            long var9 = world3.getGameTime();
            if (this.chest == null || !storage(world3, this.chest)) {
                this.far2(who, world3);
            } else if (this.step2 == 0) {
                double dx = who.getX() - (this.chest.getX() + 0.5);
                double dz = who.getZ() - (this.chest.getZ() + 0.5);
                if (Math.hypot(dx, dz) <= 1.8 && Math.abs(who.getY() - this.chest.getY()) < 2.5) {
                    this.stop(who);
                    Box.open(world3, this.chest);
                    this.opens = this.chest;
                    Gaze.eye3(who, Vec3.atCenterOf(this.chest));
                    this.step2 = 1;
                    this.pauseTo = var9 + 10L;
                } else if (var9 - this.with > 1200L) {
                    McFriend.LOGGER.info("Боря: дома — до сундука {} с рудой не дошёл, 5 минут его не беру", this.chest.toShortString());
                    this.chestNoRoad = this.chest;
                    this.chestNoRoadTo = var9 + CHEST_NO_ROAD;
                    this.ended = true;
                } else {
                    if (who.tickCount - this.sentOffIn >= 20) {
                        this.sentOffIn = who.tickCount;
                        if (who.sendTo(this.chest)) {
                            this.trip = who.trip();
                        }
                    }
                }
            } else {
                Gaze.eye3(who, Vec3.atCenterOf(this.chest));
                if (var9 >= this.pauseTo) {
                    if (this.step2 == 1) {
                        Container boxN = Storage.container(world3, this.chest);
                        SlotStore store = boxN == null ? Storage.handler(world3, this.chest) : null;
                        int n = boxN != null ? placed2(who, boxN) : store != null ? placed2(who, store) : 0;
                        this.placed += n;
                        McFriend.LOGGER.info("Боря: дома — положил руду в сундук {}: {} шт.", this.chest.toShortString(), n);
                        who.swing(InteractionHand.MAIN_HAND);
                        this.step2 = 2;
                        this.pauseTo = var9 + 10L;
                    } else {
                        this.closes2(world3);
                        this.far2(who, world3);
                    }
                }
            }
        }
    }

    private void far2(BoryaEntity who, ServerLevel world3) {
        this.closes2(world3);
        if (this.chest2 < 4 && !carry(who).isEmpty()) {
            BlockPos other = this.reachableChest(who, world3);
            if (other != null && !other.equals(this.chest)) {
                this.chest = other;
                this.chest2++;
                this.step2 = 0;
                this.with = world3.getGameTime();
                this.sentOffIn = -1073741824;
            } else {
                this.ended = true;
            }
        } else {
            this.ended = true;
        }
    }

    static int placed2(BoryaEntity who, Container boxN) {
        int placed = placed2(who, put -> fromAbove(boxN, put));
        boxN.setChanged();
        return placed;
    }

    // Как воронка сверху (canPlaceItem и сторона UP), но стопка - не больше предела хранилища: воронка носит по одной
    // вещи и предел не смотрит, а целую стопку setItem обрезал бы, и остаток пропал бы. Возвращает, что не влезло.
    static ItemStack fromAbove(Container boxN, ItemStack put) {
        return Excess.inBoxN(boxN, put, openFromAbove(boxN, put));
    }

    private static IntPredicate openFromAbove(Container boxN, ItemStack put) {
        if (!(boxN instanceof WorldlyContainer sided)) {
            return slot -> boxN.canPlaceItem(slot, put);
        }

        return slot -> boxN.canPlaceItem(slot, put)
            && IntStream.of(sided.getSlotsForFace(Direction.UP)).anyMatch(open -> open == slot)
            && sided.canPlaceItemThroughFace(slot, put, Direction.UP);
    }

    // В хранилище мода: через SlotStore.put, что не легло, остаётся в мешке.
    static int placed2(BoryaEntity who, SlotStore store) {
        return placed2(who, store::put);
    }

    // Руда из мешка в хранилище: into кладёт часть и возвращает то, что не легло.
    private static int placed2(BoryaEntity who, UnaryOperator<ItemStack> into) {
        Map<Item, Integer> carry = carry(who);
        Container sack = who.bag();
        int placed = 0;

        for (int i = 0; i < sack.getContainerSize(); i++) {
            ItemStack s = sack.getItem(i);
            Integer may = s.isEmpty() ? null : carry.get(s.getItem());
            if (may != null && may > 0) {
                int howMany = Math.min(may, s.getCount());
                ItemStack put = s.copyWithCount(howMany);
                ItemStack NOT = into.apply(put);
                int lay = howMany - NOT.getCount();
                if (lay > 0) {
                    s.shrink(lay);
                    sack.setItem(i, s.isEmpty() ? ItemStack.EMPTY : s);
                    carry.put(put.getItem(), may - lay);
                    who.pickaxe().fromGave(put.getItem(), lay);
                    placed += lay;
                }
            }
        }

        sack.setChanged();
        return placed;
    }

    private void stop(BoryaEntity who) {
        if (this.trip >= 0 && who.trip() == this.trip) {
            who.stop();
        }

        this.trip = -1;
    }

    private void closes2(ServerLevel world3) {
        if (this.opens != null) {
            Box.close(world3, this.opens);
            this.opens = null;
        }
    }

    @Override
    public boolean done(BoryaEntity who) {
        return this.ended;
    }

    @Override
    public void end(BoryaEntity who) {
        this.stop(who);
        if (who.level() instanceof ServerLevel world3) {
            this.closes2(world3);
        }

        this.chest = null;
        // Ничего не положил (место не приняло, не дошёл, прервали) - смотреть снова не через 40 тиков, а как
        // при «сундука нет», иначе дело берётся заново каждые две секунды, а руда так и лежит в мешке.
        this.lookIn = who.level().getGameTime() + (this.placed == 0 ? 200L : 0L);
    }
}
