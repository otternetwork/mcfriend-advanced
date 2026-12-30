package net.donila.friend.task;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import net.donila.friend.McFriend;
import net.donila.friend.box.Box;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.home.HomeMemory;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.Remark;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Готовит сырое мясо и рыбу: если у дома (до 32 блоков) есть свободная печь или коптильня, а топливо есть в мешке
 * или в сундуке дома, Боря берёт топливо, идёт к печке, кладёт пару штук сырого и топливо, ждёт рядом и забирает своё
 * готовое. Пока так можно, сырое он не ест (если не совсем голоден) и голодному игроку не отдаёт ({@link Eat}).
 * Нет печки или топлива - сырое лежит в мешке, как раньше. Сама работа с печкой - {@link FurnaceWork}.
 *
 * <p>По мотивам Serj-Kir/mcfriend-remake task/Готовит.java (автор мода - DoNila).
 */
public final class Cooking implements Task {
    static final int RANK = 2;
    /** Сколько сырого за раз: «пару штук». */
    static final int BATCH = 2;
    static final int FAR = 32;
    static final int LOOK_EVERY = 100;
    static final int NOTHING_AGAIN = 1200;
    static final int WILL_REACH = 1200;
    static final int WAIT_LONG = 1200;
    static final int CHECK_EVERY = 10;
    static final int KNOWN_FOR = 200;
    private static final Map<BoryaEntity, Cooking.Known> KNOWN = new WeakHashMap<>();
    private Cooking.Step step2 = Cooking.Step.GO;
    private BlockPos furnace;
    private BlockPos fuelChest;
    private Item raw;
    private Item cooked;
    private int howMany;
    private int put;
    private int taken;
    private long stepWith;
    private long lookTo;
    private int notLeftPlace;
    private boolean said;
    private boolean ended;
    private final Parcel parcel = new Parcel();
    private final ToTheChest toChest = new ToTheChest();
    // Сундук с топливом, до которого не дошёл, и до какого тика его не брать: иначе через 5 с он шёл к нему снова.
    static final long CHEST_NO_ROAD = 6000L;
    private BlockPos chestNoRoad;
    private long chestNoRoadTo = -1L;

    @Override
    public String name() {
        return "готовит еду";
    }

    @Override
    public String doing() {
        return switch (this.step2) {
            case FUEL -> "берёт топливо из сундука";
            case GO -> "идёт к печке";
            case PUT -> "кладёт в печку";
            case WAIT -> "ждёт у печки";
        };
    }

    @Override
    public int rank() {
        return RANK;
    }

    /**
     * Сырое сейчас ждёт печки: у дома есть свободная печь или коптильня и топливо (в мешке, в сундуке дома или огонь в
     * самой печке), или он уже жарит. Ответ помнится 10 с: его спрашивает Eat каждый тик.
     */
    static boolean cooksFirst(BoryaEntity who) {
        if (!(who.level() instanceof ServerLevel world3)) {
            return false;
        }

        if (who.tasks().current() instanceof Cooking) {
            return true;
        }

        HomeMemory.Home home = who.home().home();
        if (home == null) {
            return false;
        }

        long now2 = world3.getGameTime();
        Cooking.Known known = KNOWN.get(who);
        if (known != null && now2 >= known.with() && now2 - known.with() < KNOWN_FOR) {
            return known.yes();
        }

        // Огонь, что ещё горит в печке (хотя бы на одну вещь), - тоже топливо: claims его так же считает.
        // Сундук, до которого недавно не дошёл, claims не берёт - не считается и тут, иначе сырое ждало бы зря.
        Cooking cooking = who.tasks().find(Cooking.class);
        BlockPos noRoad = cooking == null ? null : cooking.chestNoRoad(world3);
        Container furnace2 = FurnaceWork.at(world3, FurnaceWork.freeNear(world3, center(home), FAR));
        boolean yes = furnace2 != null
            && (FurnaceWork.fuelInBag(who) || FurnaceWork.fire(furnace2) >= FurnaceWork.PER_ITEM
                || WoodenThings.chestWith(who, world3, FurnaceWork::fuel, noRoad) != null);
        KNOWN.put(who, new Cooking.Known(now2, yes));
        return yes;
    }

    // Сундук с топливом, до которого недавно не дошёл зря, или null: выбор сундука его пропускает.
    private BlockPos chestNoRoad(ServerLevel world3) {
        return world3.getGameTime() < this.chestNoRoadTo ? this.chestNoRoad : null;
    }

    private static BlockPos center(HomeMemory.Home home) {
        return BlockPos.containing(home.x(), home.lower(), home.z());
    }

    /**
     * Стоит у дома - там же, где ищется печка (FAR от центра дома, 24 по высоте). Так готовка начинается и при игроке
     * рядом, когда byHome выключен; дела важнее (ранг выше) планировщик ей и так не уступит.
     */
    private static boolean nearHome(BoryaEntity who, HomeMemory.Home home) {
        BlockPos center = center(home);
        double dx = who.getX() - (center.getX() + 0.5);
        double dz = who.getZ() - (center.getZ() + 0.5);
        return dx * dx + dz * dz <= (double)FAR * FAR && Math.abs(who.getY() - center.getY()) <= 24.0;
    }

    private static Item mostRaw(Container bag) {
        Map<Item, Integer> tally = new HashMap<>();

        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack s = bag.getItem(i);
            if (!s.isEmpty() && Eat.raw(s) && s.getComponentsPatch().isEmpty()) {
                tally.merge(s.getItem(), s.getCount(), Integer::sum);
            }
        }

        return tally.entrySet().stream().max(Entry.comparingByValue()).map(Entry::getKey).orElse(null);
    }

    @Override
    public boolean claims(BoryaEntity who) {
        if (!(who.level() instanceof ServerLevel world3) || !HouseholdChests.mayWork(who) || who.enemy().alert()) {
            return false;
        }

        HomeMemory.Home home = who.home().home();
        long now2 = world3.getGameTime();
        if (home == null || now2 < this.lookTo || !who.byHome() && !nearHome(who, home)) {
            return false;
        }

        this.lookTo = now2 + LOOK_EVERY;
        Item kind = mostRaw(who.bag());
        if (kind == null) {
            return false;
        }

        BlockPos found = FurnaceWork.freeNear(world3, center(home), FAR);
        Container furnace2 = FurnaceWork.at(world3, found);
        ItemStack result = furnace2 == null ? ItemStack.EMPTY : FurnaceWork.result(world3, furnace2, new ItemStack(kind));
        if (result.isEmpty()) {
            this.lookTo = now2 + NOTHING_AGAIN;
            return false;
        }

        int items = Math.min(BATCH, Box.count(who.bag(), s -> s.is(kind) && s.getComponentsPatch().isEmpty()));
        BlockPos chest = null;
        if (FurnaceWork.fire(furnace2) < items * FurnaceWork.PER_ITEM && !FurnaceWork.fuelInBag(who)) {
            chest = WoodenThings.chestWith(who, world3, s -> FurnaceWork.fuel(s) && Box.room(who.bag(), s.copyWithCount(1)) > 0,
                this.chestNoRoad(world3));
            if (chest == null) {
                this.lookTo = now2 + NOTHING_AGAIN;
                return false;
            }
        }

        this.furnace = found;
        this.fuelChest = chest;
        this.raw = kind;
        this.cooked = result.getItem();
        this.howMany = items;
        return true;
    }

    @Override
    public void begin(BoryaEntity who) {
        this.ended = false;
        this.said = false;
        this.put = 0;
        this.taken = 0;
        this.notLeftPlace = 0;
        this.stepWith = who.level().getGameTime();
        this.parcel.reset();
        if (this.fuelChest != null) {
            this.step2 = Cooking.Step.FUEL;
            this.toChest.began2(who, this.fuelChest);
        } else {
            this.step2 = Cooking.Step.GO;
        }

        McFriend.LOGGER.info("Боря: готовит — {} × {} в печку {}{}", this.howMany, this.raw, this.furnace.toShortString(),
            this.fuelChest != null ? ", топливо из сундука " + this.fuelChest.toShortString() : "");
    }

    @Override
    public void tick(BoryaEntity who) {
        if (!(who.level() instanceof ServerLevel world3) || this.ended) {
            return;
        }

        if (who.answer3()) {
            return;
        }

        long now2 = world3.getGameTime();
        Container furnace2 = FurnaceWork.at(world3, this.furnace);
        if (furnace2 == null) {
            this.end2(AnyFurnace.locked(world3, this.furnace) ? "печка заперта, моё осталось в ней" : "печки нет");
            return;
        }

        Vec3 center = Vec3.atCenterOf(this.furnace);
        switch (this.step2) {
            case FUEL:
                ToTheChest.Result r2 = this.toChest.tick(world3, who, boxN -> this.takeFuel(who, boxN));
                if (r2 == ToTheChest.Result.NOT_STEPPED_TO) {
                    this.chestNoRoad = this.fuelChest;
                    this.chestNoRoadTo = now2 + CHEST_NO_ROAD;
                    KNOWN.remove(who);
                    this.end2("до сундука с топливом не дошёл, 5 минут его не беру");
                } else if (r2 == ToTheChest.Result.READY) {
                    this.step2 = Cooking.Step.GO;
                    this.stepWith = now2;
                }
                break;
            case GO:
                if (this.arrived(who)) {
                    if (this.parcel.go2(who)) {
                        who.stop();
                    }

                    this.step2 = Cooking.Step.PUT;
                    this.stepWith = now2;
                } else if (now2 - this.stepWith > WILL_REACH || this.notLeftPlace >= 3) {
                    this.end2("до печки не дошёл");
                } else {
                    BlockPos whereTo = WoodenThings.whereGettingUp(world3, who, this.furnace);
                    if (this.parcel.timeTo(who, center, 1.5) && !this.parcel.toward(who, whereTo, center, 1.5)) {
                        this.notLeftPlace++;
                    }
                }
                break;
            case PUT:
                Gaze.eye3(who, center);
                if (now2 - this.stepWith >= CHECK_EVERY) {
                    this.put(who, world3, furnace2, now2);
                }
                break;
            case WAIT:
                Gaze.eye3(who, center);
                if (!this.said && now2 - this.stepWith >= 30) {
                    this.said = true;
                    Remark.say2(who, Lines.COOK_WAIT, this);
                }

                if ((now2 - this.stepWith) % CHECK_EVERY == 0) {
                    this.waits(who, world3, furnace2, now2);
                }
        }
    }

    private void takeFuel(BoryaEntity who, Container boxN) {
        int moved = Box.move(boxN, who.bag(), IronThings::coal, 2);
        if (moved == 0) {
            moved = Box.move(boxN, who.bag(), WoodenThings::plank, 4);
        }

        if (moved == 0) {
            moved = Box.move(boxN, who.bag(), WoodenThings::log, 1);
        }

        McFriend.LOGGER.info("Боря: готовит — взял из сундука {} шт. топлива", moved);
    }

    private boolean arrived(BoryaEntity who) {
        double dx = who.getX() - (this.furnace.getX() + 0.5);
        double dz = who.getZ() - (this.furnace.getZ() + 0.5);
        return Math.hypot(dx, dz) <= 2.0 && Math.abs(who.getY() - this.furnace.getY()) < 2.5;
    }

    private void put(BoryaEntity who, ServerLevel world3, Container furnace2, long now2) {
        // Перед тем как класть - заново: печка могла занять игрок, пока Боря шёл.
        if (!FurnaceWork.free(world3, this.furnace)) {
            this.end2("печка занята");
            return;
        }

        this.put = FurnaceWork.putIn(who, furnace2, this.raw, this.howMany);
        if (this.put <= 0) {
            this.end2("сырого в мешке нет");
            return;
        }

        boolean hot = FurnaceWork.heat(who, world3, furnace2, this.put);
        if (!hot && FurnaceWork.fire(furnace2) <= 0) {
            // Брёвна есть, а доскам нет места в мешке: через 5 с он положил бы сырое в печку снова.
            this.lookTo = now2 + NOTHING_AGAIN;
            this.end2("топить нечем");
            return;
        }

        who.swing(InteractionHand.MAIN_HAND);
        world3.playSound(null, this.furnace, SoundEvents.STONE_PLACE, SoundSource.BLOCKS, 0.5F, 1.3F);
        McFriend.LOGGER.info("Боря: готовит — положил в печку {} {} × {}, огня на всё: {}", this.furnace.toShortString(), this.put, this.raw, hot);
        this.step2 = Cooking.Step.WAIT;
        this.stepWith = now2;
    }

    private void waits(BoryaEntity who, ServerLevel world3, Container furnace2, long now2) {
        // Игрок у печки с открытым окном - ничего не трогает, ждёт.
        if (FurnaceWork.playerAtIt(world3, this.furnace)) {
            if (now2 - this.stepWith > WAIT_LONG) {
                this.end2("у печки игрок, жду слишком долго");
            }

            return;
        }

        int took = FurnaceWork.takeOut(who, furnace2, this.cooked, this.put - this.taken);
        if (took > 0) {
            this.taken += took;
            who.swing(InteractionHand.MAIN_HAND);
            world3.playSound(null, who.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.3F, 1.2F);
            McFriend.LOGGER.info("Боря: готовит — забрал из печки {} × {}", took, this.cooked);
        }

        if (this.taken >= this.put) {
            this.end2("");
            return;
        }

        ItemStack entrance = furnace2.getItem(FurnaceWork.ENTRANCE);
        ItemStack exit = furnace2.getItem(FurnaceWork.EXIT);
        if (!entrance.is(this.raw) && !exit.is(this.cooked)) {
            this.end2("моего в печке больше нет");
        } else if (entrance.is(this.raw) && FurnaceWork.fire(furnace2) <= 0 && !FurnaceWork.heat(who, world3, furnace2, 1)
            && FurnaceWork.fire(furnace2) <= 0) {
            this.end2("огонь погас, топить нечем");
        } else if (now2 - this.stepWith > WAIT_LONG) {
            this.end2("печка жарит слишком долго");
        } else if (exit.is(this.cooked) && Box.room(who.bag(), new ItemStack(this.cooked)) <= 0) {
            this.end2("готовое некуда положить, мешок полон");
        }
    }

    private void end2(String whySo) {
        this.ended = true;
        if (!whySo.isEmpty()) {
            McFriend.LOGGER.info("Боря: готовит — у печки {}: {}", this.furnace == null ? "-" : this.furnace.toShortString(), whySo);
        }
    }

    @Override
    public boolean done(BoryaEntity who) {
        return this.ended;
    }

    @Override
    public void end(BoryaEntity who) {
        if (this.parcel.go2(who)) {
            who.stop();
        }

        if (who.level() instanceof ServerLevel world3) {
            this.toChest.closes2(world3);
            this.collect(who, world3);
        }

        if (this.furnace != null) {
            Gaze.release2(who, Vec3.atCenterOf(this.furnace));
        }

        this.parcel.reset();
        this.ended = true;
    }

    // Дело кончилось или его прервали: своё готовое забрать, своё непрожаренное вернуть в мешок - не больше, чем
    // положил. У печки игрок - не трогает: вещи остаются в печке, игрок их видит.
    private void collect(BoryaEntity who, ServerLevel world3) {
        int mine = this.put - this.taken;
        Container furnace2 = FurnaceWork.at(world3, this.furnace);
        if (mine <= 0 || furnace2 == null) {
            return;
        }

        if (FurnaceWork.playerAtIt(world3, this.furnace)) {
            McFriend.LOGGER.info("Боря: готовит — бросил, у печки {} игрок: моё ({}) осталось в печке", this.furnace.toShortString(), mine);
            return;
        }

        int took = FurnaceWork.takeOut(who, furnace2, this.cooked, mine);
        this.taken += took;
        int back = FurnaceWork.takeBack(who, furnace2, this.raw, mine - took);
        this.put -= back;
        if (took > 0 || back > 0) {
            who.swing(InteractionHand.MAIN_HAND);
        }

        McFriend.LOGGER.info("Боря: готовит — уходя, забрал готового {}, вернул сырого {}, в печке моего осталось {}",
            took, back, Math.max(0, this.put - this.taken));
    }

    private enum Step {
        FUEL,
        GO,
        PUT,
        WAIT;
    }

    private record Known(long with, boolean yes) {
    }
}
