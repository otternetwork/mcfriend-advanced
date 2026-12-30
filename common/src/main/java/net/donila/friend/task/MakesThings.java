package net.donila.friend.task;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.donila.friend.platform.Platform;
import net.donila.friend.McFriend;
import net.donila.friend.box.Box;
import net.donila.friend.box.Storage;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.BoryaSack;
import net.donila.friend.home.BoryaBed;
import net.donila.friend.home.HomeMemory;
import net.donila.friend.skills.BoryaSkills;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.Remark;
import net.donila.friend.wood.Request;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class MakesThings implements Task, Crafts {
    static final int RANK = 1;
    static final int LOOK_EVERY = 40;
    static final int BY_CHEST = 10;
    static final int WILL_REACH = 1200;
    static final int WAIT_ANSWER = 1200;
    static final double TOWARD_YOU_DAT = 3.5;
    private MakesThings.Step decision;
    private MakesThings.Step step2;
    private boolean ended;
    private BlockPos chest;
    private WoodenThings.Thing thing2;
    private WoodenThings.Tier tier;
    private BlockPos craftingTable;
    private boolean temporary;
    private final List<WoodenThings.Order> does = new ArrayList<>();
    private int stoneMust;
    private Workshop workshop;
    private final List<IronThings.ArmorPiece> armorPiece = new ArrayList<>();
    private Smeltery smelter;
    private BlockPos furnace;
    private int ironMust;
    private boolean placesFurnace;
    private boolean askedReturn;
    private boolean willSayBroke;
    private MakesThings.Places places;
    private BlockPos whereTo;
    private boolean byYouDat;
    private UUID shownBy;
    private long waitTo;
    private Player you;
    private int trip = -1;
    private BlockPos sentOff;
    private long goNotEarly;
    private int notLeftPlace;
    private long stepWith;
    private boolean byChest;
    private BlockPos opens;
    private long pauseTo;
    // Верстак, до которого не дошёл, и до какого тика его не брать: иначе через 2 с он шёл к нему снова.
    static final long TABLE_NO_ROAD = 6000L;
    private BlockPos tableNoRoad;
    private long tableNoRoadTo = -1L;
    // То же для сундука дома (доски, камень, железо, топливо, готовое, лишнее): claims через 2 с выбирал его снова.
    private BlockPos chestNoRoad;
    private long chestNoRoadTo = -1L;
    // Набор с собой не собрался: до какого тика его не собирать и сколько дерева тогда было в мешке и сундуках дома.
    // Раньше он пробовал снова через 2 с (307 раз за 14 минут) и каждый раз сбивал «nothing to do».
    static final long SET_LATER = 6000L;
    private long setLaterTo = -1L;
    private SetWood setLaterWood;
    // Инструмент за верстаком не вышел (мешок полон, доскам или палкам нет места): до какого тика не пилить на вещи,
    // какая не вышла (null - сам верстак) и что тогда было в мешке и сундуках. Раньше он пробовал снова каждые 2 с.
    static final long TOOLS_LATER = 6000L;
    private long toolsLaterTo = -1L;
    private ToolsWood toolsLaterWood;
    private WoodenThings.Product toolsLaterWhat;
    // Верстак или печку поставить некуда (у дома нет места): до какого тика не пробовать снова. Раньше он брался за это
    // каждые 2 с (t134mine: «FURNACE []» - «некуда поставить» - «кончилось само»). Игрок рядом снимает паузу: тогда он
    // спрашивает, куда поставить.
    static final long PLACE_LATER = 6000L;
    private long placeLaterTo = -1L;
    private boolean movedOver;
    private Vec3 youStands;
    static final double YOU_SHIFT = 3.0;

    @Override
    public String name() {
        if (this.step2 == null) {
            return "делает себе вещи";
        }

        return switch (this.step2) {
            case READY -> "берёт инструмент из сундука";
            case TREE -> "берёт дерево из сундука";
            case CRAFTING_TABLE -> "ставит верстак";
            case MAKES -> this.workshop != null && this.workshop.now2() != null ? this.workshop.now2().task2() : "делает себе вещи";
            case EXCESS -> "кладёт дерево в сундук";
            case TRIP -> "идёт за деревом";
            case ASKED -> "просит дерево";
            case STREET2 -> "забирает свой верстак";
            case STONE -> "берёт булыжник из сундука";
            case STONE_GIVE -> "просит булыжник";
            case SET -> "делает себе вещи";
            case DIG_STONE -> "идёт за камнем";
            case IRON -> "берёт железо из сундука";
            case FUEL -> "берёт топливо из сундука";
            case IRON_GIVE -> "просит железо";
            case FURNACE -> "ставит печку";
            case SMELTER -> "плавит железо";
            case RETURN -> "просит вернуть";
            case UNDER_BACK -> "подбирает своё у печки";
            case STREET -> "забирает свою печку";
            case FURNACE_STONE -> "просит булыжник";
        };
    }

    @Override
    public ItemStack master() {
        return this.step2 == MakesThings.Step.MAKES && this.workshop != null ? this.workshop.master() : ItemStack.EMPTY;
    }

    // Булыжник на каменные инструменты по дороге к верстаку на мост и столб не тратит.
    @Override
    public boolean reserves(BoryaEntity who, ItemStack stack) {
        boolean stoneTools = this.stoneMust > 0 || this.does.stream().anyMatch(order -> order.tier() == WoodenThings.Tier.STONE);
        return stoneTools && WoodenThings.stone2(stack);
    }

    static boolean makesNearbyWithYou(BoryaEntity who) {
        return who.tasks().current() instanceof MakesThings d3 && d3.youStands != null;
    }

    static boolean youLeave(BoryaEntity who) {
        if (who.tasks().current() instanceof MakesThings d3 && d3.youStands != null) {
            Player you = WoodenThings.youNearby(who);
            return you == null || you.position().distanceTo(d3.youStands) > 3.0;
        } else {
            return false;
        }
    }

    @Override
    public String doing() {
        return (this.step2 == null ? "" : this.step2.name().toLowerCase())
            + (this.does.isEmpty() ? "" : " " + this.does)
            + (this.armorPiece.isEmpty() ? "" : " " + this.armorPiece)
            + (this.places == null ? "" : ", верстак: " + this.places.name().toLowerCase());
    }

    @Override
    public int rank() {
        return 1;
    }

    /** Верстак или печку на место, которое показал игрок, ставит с его правами; остальное - своё дело. */
    @Override
    public UUID doneFor(BoryaEntity who) {
        return who.tasks().current() == this ? this.shownBy : null;
    }

    @Override
    public boolean claims(BoryaEntity who) {
        if (who.level() instanceof ServerLevel world3
            && WoodenThings.mines2()
            && !who.ordered()
            && !who.isSleeping()
            && !who.isInWater()
            && !who.inFaint()
            && (!who.angry() || who.angryBehindFurnace())
            && who.firewood() == null) {
            Task now2 = who.tasks().current();
            if (now2 != null && !(now2 instanceof NothingToDo) && !(now2 instanceof HomeIdle) && !(now2 instanceof AtEntrance)) {
                return false;
            }

            if (who.tickCount % 40 != 0) {
                return false;
            }

            this.decision = this.decision2(who, world3);
            return this.decision != null;
        } else {
            return false;
        }
    }

    private MakesThings.Step decision2(BoryaEntity who, ServerLevel world3) {
        WoodStock z2 = who.stockTree();
        HomeMemory.Home home = who.home().home();
        List<WoodenThings.Order> need2 = WoodenThings.need2(who);
        this.does.clear();
        this.chest = null;
        this.thing2 = null;
        this.tier = null;
        this.craftingTable = null;
        this.stoneMust = 0;
        this.armorPiece.clear();
        this.furnace = null;
        this.ironMust = 0;
        IronThings.Spread jr = null;
        if (IronThings.makes()) {
            who.stockIron().waitSmelter(who, world3, 0);
            who.stockIron().recount();
            jr = who.stockIron().spread(who, world3);
            MakesThings.Step urgent = this.ironUrgent(who, world3);
            if (urgent != null) {
                return urgent;
            }
        }

        BlockPos street = z2.streetCraftingTable();
        if (street != null) {
            if (world3.isLoaded(street) && world3.getBlockState(street).is(Blocks.CRAFTING_TABLE)) {
                if ((home == null || craftingTableHome(who, world3, home, street)) && street.distSqr(who.blockPosition()) <= 1024.0) {
                    this.craftingTable = street;
                    return MakesThings.Step.STREET2;
                }
            } else {
                z2.streetCraftingTable(null);
            }
        }

        if (home == null && WoodenThings.youNearby(who) == null) {
            return null;
        }

        WoodenThings.Tree inSack = WoodenThings.inSack(who);
        if (need2.isEmpty()) {
            MakesThings.Step iron = jr == null ? null : this.iron(who, world3, jr, home);
            if (iron != null) {
                return iron;
            }

            if (jr != null) {
                this.armorPiece.addAll(madeFits(who, jr.armorPieceNow));
                this.leaveWithoutSawing(who, world3, home, inSack);
            }

            if (!this.empty()) {
                return this.tree(who, world3, z2, home, inSack);
            } else if (!WoodenThings.setFull(who) && setFits(who) && this.setMayTry(who, world3)) {
                return inSack.inPlank() >= WoodenThings.plankOnPrepSet(who) ? MakesThings.Step.SET : this.tree(who, world3, z2, home, inSack);
            } else if (home != null
                && who.stockBlock().byOwnHome(who)
                && (who.stockIron().coldOre(world3) <= 0 || !Furnace.existsThanHeatIt(who))
                && SpareTree.of(who.bag()).worthTrip()) {
                SpareTree spare = SpareTree.of(who.bag());
                this.chest = WoodenThings.chestWhereTo(who, world3, spare::gives, this.chestNoRoad(world3));
                if (this.chest != null) {
                    return MakesThings.Step.EXCESS;
                }
            }

            return jr == null ? null : this.ironThen(who, world3, jr, home);
        } else {
            if (home != null) {
                for (WoodenThings.Order z1 : need2) {
                    WoodenThings.Thing in = z1.thing2();
                    List<ItemStack> my = WoodenThings.my(who, in);

                    for (BlockPos p : WoodenThings.chestHome(who, world3)) {
                        Container boxN = p.equals(this.chestNoRoad(world3)) ? null : Box.at(world3, p);
                        ItemStack ready = boxN == null ? ItemStack.EMPTY : WoodenThings.readyIn(boxN, in, my, z1.tier());
                        // Готовый инструмент брать, только если мешок его примет: иначе takeReady клал его обратно,
                        // и через 2 с Боря шёл к сундуку снова.
                        if (!ready.isEmpty() && bagTakes(who, ready)) {
                            this.chest = p;
                            this.thing2 = in;
                            this.tier = z1.tier();
                            return MakesThings.Step.READY;
                        }
                    }
                }
            }

            MakesThings.Step iron = jr == null ? null : this.iron(who, world3, jr, home);
            if (iron != null) {
                return iron;
            }

            int stoneByHim = WoodenThings.stoneByHim(who);
            int stone2OnPrepAll = WoodenThings.stoneOnPrep(WoodenThings.stone(need2));
            if (home != null && stone2OnPrepAll > stoneByHim) {
                BlockPos withStone = WoodenThings.chestWith(who, world3, WoodenThings::stone2, this.chestNoRoad(world3));
                if (withStone != null && who.bag() instanceof BoryaSack sack && sack.canAddItem(new ItemStack(Items.COBBLESTONE))) {
                    this.chest = withStone;
                    this.stoneMust = stone2OnPrepAll - stoneByHim;
                    return MakesThings.Step.STONE;
                }
            }

            List<WoodenThings.Order> waitMore = WoodenThings.waitStone(need2, stoneByHim);
            if (!waitMore.isEmpty()
                && home != null
                && z2.ladder() != null
                && who.blockPosition().distSqr(z2.ladder()) < 256.0
                && Pickaxe.tierPickaxe() >= 1
                && who.existsPickaxe()
                && BlockStock.day(world3)
                && !Sleep.youLayDown(world3, who)
                && who.meters().value("энергия") >= 5.0) {
                this.stoneMust = WoodenThings.stoneOnPrep(waitMore);
                return MakesThings.Step.DIG_STONE;
            }

            this.does.addAll(madeFits(who, WoodenThings.madeFrom(who, world3, need2, stoneByHim)));
            if (jr != null) {
                this.armorPiece.addAll(madeFits(who, jr.armorPieceNow));
            }

            this.leaveWithoutSawing(who, world3, home, inSack);
            if (!this.empty()) {
                return this.tree(who, world3, z2, home, inSack);
            }

            List<WoodenThings.Order> wait = WoodenThings.waitStone(need2, stoneByHim);
            if (!wait.isEmpty()) {
                boolean self = WoodenThings.willGetSelf(who, world3, WoodenThings.Tier.STONE);
                if (!self && !z2.stoneAsked() && WoodenThings.youNearby(who) != null) {
                    return MakesThings.Step.STONE_GIVE;
                } else if (home != null
                    && self
                    && who.existsPickaxe()
                    && BlockStock.day(world3)
                    && !Wood.rain(world3, who)
                    && !Sleep.youLayDown(world3, who)
                    && who.meters().value("энергия") >= 5.0) {
                    this.stoneMust = WoodenThings.stoneOnPrep(wait);
                    return MakesThings.Step.DIG_STONE;
                } else if (!WoodenThings.setFull(who) && setFits(who) && this.setMayTry(who, world3)) {
                    return inSack.inPlank() >= WoodenThings.plankOnPrepSet(who) ? MakesThings.Step.SET : this.tree(who, world3, z2, home, inSack);
                } else {
                    return jr == null ? null : this.ironThen(who, world3, jr, home);
                }
            } else {
                return jr == null ? null : this.ironThen(who, world3, jr, home);
            }
        }
    }

    private MakesThings.Step tree(BoryaEntity who, ServerLevel world3, WoodStock z2, HomeMemory.Home home, WoodenThings.Tree inSack) {
        BlockPos nearby = this.reachableTableHome(who, world3, home);
        boolean craftingTableExists = nearby != null || WoodenThings.craftingTableInSack(who);
        WoodenThings.Tree all2 = home == null ? inSack : inSack.plus(WoodenThings.inChest(who, world3));
        int SET = this.empty() ? WoodenThings.plankOnPrepSet(who) : 0;
        int must = WoodenThings.plankOnPrep(this.does, !craftingTableExists && !this.empty(), all2.stick()) + SET + this.plankWithTop();
        // Дом ждёт ремонта после взрыва: доски в сундуке - его материал (HomeRepair их не бронирует), а поход за
        // деревом увёл бы Борю от дома, где ждёт предложение. Набор с собой подождёт, пока ремонт не кончится.
        if (this.empty() && who.homeRepair().remaining() > 0 && inSack.inPlank() < must) {
            return null;
        }
        if (all2.inPlank() >= must) {
            if (inSack.inPlank() < WoodenThings.plankOnPrep(this.does, !craftingTableExists && !this.empty(), inSack.stick()) + SET + this.plankWithTop()) {
                this.chest = WoodenThings.chestWith(who, world3, s -> WoodenThings.tree(s) && bagTakes(who, s), this.chestNoRoad(world3));
                return this.chest != null ? MakesThings.Step.TREE : null;
            } else if (this.empty()) {
                return MakesThings.Step.SET;
            } else if (nearby != null) {
                this.craftingTable = nearby;
                return MakesThings.Step.MAKES;
            } else {
                return craftingTableFits(who) && this.placeMayTry(who, world3) ? MakesThings.Step.CRAFTING_TABLE : null;
            }
        } else if (!z2.treeNo(world3)) {
            if (!tripFits(who.bag(), BoryaSkills.bagSlots())) {
                return null;
            }

            if (!BlockStock.day(world3) || Wood.rain(world3, who) || Sleep.youLayDown(world3, who) || who.meters().value("энергия") < 5.0) {
                return null;
            } else {
                return home == null && WoodenThings.youNearby(who) == null ? null : MakesThings.Step.TRIP;
            }
        } else {
            return !z2.askedTree2() && WoodenThings.youNearby(who) != null ? MakesThings.Step.ASKED : null;
        }
    }

    private static BlockPos craftingTableHome(BoryaEntity who, ServerLevel world3, HomeMemory.Home home) {
        return WoodenThings.craftingTableNearby(world3, home == null ? who.blockPosition() : BlockPos.containing(home.x(), home.lower(), home.z()));
    }

    // Ближний к дому верстак, если до него недавно не пытался дойти зря; иначе как будто верстака нет.
    private BlockPos reachableTableHome(BoryaEntity who, ServerLevel world3, HomeMemory.Home home) {
        BlockPos nearby = craftingTableHome(who, world3, home);
        return nearby != null && nearby.equals(this.tableNoRoad) && world3.getGameTime() < this.tableNoRoadTo ? null : nearby;
    }

    // Сундук дома, до которого недавно не дошёл зря, или null: выбор сундука его пропускает, как будто его нет.
    private BlockPos chestNoRoad(ServerLevel world3) {
        return world3.getGameTime() < this.chestNoRoadTo ? this.chestNoRoad : null;
    }

    // Верстак из 4 досок делать, только если мешок его примет: с полным мешком верстак падал на землю,
    // «верстак поставить не вышло», и в следующий раз он делал новый из следующих досок.
    private static boolean craftingTableFits(BoryaEntity who) {
        return WoodenThings.craftingTableInSack(who)
            || bagTakesAfter(who, new ItemStack(Items.CRAFTING_TABLE), WoodenThings::plank, 4);
    }

    // Набор с собой (верстак и палки) собирать, только если мешок их примет, иначе они тоже падали на землю.
    private static boolean setFits(BoryaEntity who) {
        return craftingTableFits(who)
            && (Box.count(who.bag(), WoodenThings::stick) >= 2
                || bagTakesAfter(who, new ItemStack(Items.STICK, 4), WoodenThings::plank, 2));
    }

    // Вещь за верстаком делать, только если мешок её примет: Workshop кладёт её в мешок, а без места она падала
    // на землю (доспех надевается уже из мешка), и в следующий раз он делал её снова из нового железа.
    private static <T extends WoodenThings.Product> List<T> madeFits(BoryaEntity who, List<T> what) {
        List<T> fits = new ArrayList<>();
        for (T in : what) {
            if (bagTakesAfter(who, new ItemStack(in.object()), IronThings::ingot, in.iron())) {
                fits.add(in);
            }
        }

        return fits;
    }

    private static boolean craftingTableHome(BoryaEntity who, ServerLevel world3, HomeMemory.Home home, BlockPos except) {
        BlockPos center = BlockPos.containing(home.x(), home.lower(), home.z());
        BlockPos in = WoodenThings.craftingTableNearby(world3, center);
        return in != null && !in.equals(except) && BoryaBed.inHome(home, in);
    }

    @Override
    public void begin(BoryaEntity who) {
        this.step2 = this.decision;
        this.decision = null;
        this.ended = false;
        this.workshop = null;
        this.temporary = false;
        this.places = this.step2 != MakesThings.Step.CRAFTING_TABLE && this.step2 != MakesThings.Step.FURNACE ? null : MakesThings.Places.WITH_DOES;
        this.placesFurnace = this.step2 == MakesThings.Step.FURNACE;
        who.stockIron().placesFurnace = this.placesFurnace;
        this.smelter = this.step2 == MakesThings.Step.SMELTER && this.furnace != null ? new Smeltery(this.furnace) : null;
        this.askedReturn = false;
        this.willSayBroke = false;
        this.whereTo = null;
        this.byYouDat = false;
        this.shownBy = null;
        this.you = null;
        this.trip = -1;
        this.sentOff = null;
        this.notLeftPlace = 0;
        this.stepWith = who.level().getGameTime();
        this.byChest = false;
        this.opens = null;
        this.movedOver = false;
        this.pauseTo = 0L;
        Player youThere = who.home().home() == null ? WoodenThings.youNearby(who) : null;
        this.youStands = youThere == null ? null : youThere.position();
        McFriend.LOGGER
            .info(
                "Боря: добыча — {} {}{}{}",
                new Object[]{
                    this.step2,
                    this.does,
                    this.armorPiece.isEmpty() ? "" : " " + this.armorPiece,
                    this.step2 == MakesThings.Step.STONE ? " (камня взять " + this.stoneMust + ")" : ""
                }
            );
        if (this.step2 == MakesThings.Step.MAKES && this.craftingTable != null) {
            this.workshop = new Workshop(this.craftingTable, this.queue());
        }
    }

    @Override
    public boolean done(BoryaEntity who) {
        return this.ended;
    }

    @Override
    public void end(BoryaEntity who) {
        if (this.workshop != null) {
            this.workshop.throwName2(who);
        }

        if (this.smelter != null) {
            this.smelter.throwName2(who);
            this.smelter = null;
        }

        who.stockIron().placesFurnace = false;
        if (this.opens != null && who.level() instanceof ServerLevel world3) {
            Box.close(world3, this.opens);
            this.opens = null;
        }

        if (this.trip >= 0 && who.trip() == this.trip) {
            who.stop();
        }

        this.trip = -1;
        who.swimming(false);
        WoodStock z2 = who.stockTree();
        if (z2.waitAnswer() || this.places == MakesThings.Places.WAIT_SHOW) {
            z2.question = "";
            z2.answer = "";
            z2.showEnded();
            if (this.places == MakesThings.Places.WAIT_SHOW) {
                this.show(this.you, false);
            }
        }

        if (this.temporary && this.craftingTable != null && who.level() instanceof ServerLevel world3 && world3.getBlockState(this.craftingTable).is(Blocks.CRAFTING_TABLE)) {
            if (this.craftingTable.distToCenterSqr(who.position()) <= 25.0) {
                WoodenThings.tookAwayCraftingTable(who, world3, this.craftingTable);
            } else {
                z2.streetCraftingTable(this.craftingTable);
            }
        }

        this.temporary = false;
        this.workshop = null;
        this.step2 = null;
        this.youStands = null;
    }

    @Override
    public void tick(BoryaEntity who) {
        if (who.level() instanceof ServerLevel world3 && this.step2 != null) {
            long now2 = world3.getGameTime();
            if (!who.answer3()) {
                switch (this.step2) {
                    case READY:
                    case TREE:
                    case EXCESS:
                    case STONE:
                    case IRON:
                    case FUEL:
                        this.byChest(who, world3, now2);
                        break;
                    case CRAFTING_TABLE:
                    case FURNACE:
                        this.craftingTable(who, world3, now2);
                        break;
                    case MAKES:
                        this.makes(who, world3);
                        break;
                    case TRIP:
                        this.trip(who, world3);
                        break;
                    case ASKED:
                        this.asked3(who, world3, now2);
                        break;
                    case STREET2:
                        this.street(who, world3, now2);
                        break;
                    case STONE_GIVE:
                        this.askedStone(who, world3, now2);
                        break;
                    case SET:
                        boolean full = WoodenThings.withTakeSet(who, world3);
                        if (!full) {
                            this.setLater(who, world3, now2);
                        }
                        McFriend.LOGGER
                            .info(
                                "Боря: добыча — набор с собой {}: верстак {}, палок {}, досок {}{}",
                                new Object[]{
                                    full ? "собран" : "собран не весь",
                                    WoodenThings.craftingTableInSack(who),
                                    Box.count(who.bag(), WoodenThings::stick),
                                    Box.count(who.bag(), WoodenThings::plank),
                                    full ? "" : "; 5 минут не собираю, пока дерева в мешке и сундуках не прибавится"
                                }
                            );
                        this.ended = true;
                        break;
                    case DIG_STONE:
                        who.stockTree().digStone(this.stoneMust);
                        McFriend.LOGGER
                            .info(
                                "Боря: добыча — камня не хватает на {}: иду копать себе {} камня",
                                WoodenThings.waitStone(WoodenThings.need2(who), WoodenThings.stoneByHim(who)),
                                this.stoneMust
                            );
                        this.ended = true;
                        break;
                    case IRON_GIVE:
                        this.asked(who, world3, now2, Lines.IRON_GIVE, who.stockIron()::asked, "железо");
                        break;
                    case SMELTER:
                        this.smelter2(who, world3);
                        break;
                    case RETURN:
                        this.returnName(who, world3, now2);
                        break;
                    case UNDER_BACK:
                        this.underBack(who, world3, now2);
                        break;
                    case STREET:
                        this.streetFurnace(who, world3, now2);
                        break;
                    case FURNACE_STONE:
                        this.asked(who, world3, now2, Lines.FURNACE_STONE_GIVE, who.stockIron()::askedStone, "булыжник на печку");
                }
            }
        } else {
            this.ended = true;
        }
    }

    private void byChest(BoryaEntity who, ServerLevel world3, long now2) {
        if (this.chest == null || !Storage.is(world3, this.chest)) {
            this.ended = true;
        } else if (this.byChest) {
            Gaze.eye3(who, Vec3.atCenterOf(this.chest));
            if (now2 >= this.pauseTo) {
                if (!this.movedOver) {
                    Container boxN = Storage.container(world3, this.chest);
                    if (boxN != null) {
                        switch (this.step2) {
                            case READY:
                                this.takeReady(who, boxN);
                                break;
                            case TREE:
                                this.takeTree(who, boxN);
                            case CRAFTING_TABLE:
                            case MAKES:
                            case TRIP:
                            case ASKED:
                            case STREET2:
                            case STONE_GIVE:
                            case SET:
                            case DIG_STONE:
                            default:
                                break;
                            case EXCESS:
                                this.placedTree(who, boxN);
                                break;
                            case STONE:
                                this.takeStone(who, boxN);
                                break;
                            case IRON:
                                this.takeIron(who, boxN);
                                break;
                            case FUEL:
                                this.takeFuel(who, boxN);
                        }

                        boxN.setChanged();
                    }

                    who.swing(InteractionHand.MAIN_HAND);
                    this.movedOver = true;
                    this.pauseTo = now2 + 10L;
                } else {
                    Box.close(world3, this.chest);
                    this.opens = null;
                    this.ended = true;
                }
            }
        } else if (this.alongWillReach(who, world3, this.chest, 1.8)) {
            who.stop();
            this.trip = -1;
            Box.open(world3, this.chest);
            this.opens = this.chest;
            Gaze.eye3(who, Vec3.atCenterOf(this.chest));
            this.byChest = true;
            this.pauseTo = now2 + 10L;
        } else {
            if (now2 - this.stepWith > 1200L || this.notLeftPlace >= 3) {
                McFriend.LOGGER.info("Боря: добыча — до сундука {} не дошёл, 5 минут его не беру", this.chest.toShortString());
                this.chestNoRoad = this.chest.immutable();
                this.chestNoRoadTo = now2 + TABLE_NO_ROAD;
                this.ended = true;
            }
        }
    }

    private void takeReady(BoryaEntity who, Container boxN) {
        ItemStack ready = WoodenThings.readyIn(boxN, this.thing2, WoodenThings.my(who, this.thing2), this.tier);
        if (!ready.isEmpty()) {
            ItemStack take = ready.split(1);
            ItemStack remainder = who.stow(take);
            if (!remainder.isEmpty()) {
                ready.grow(remainder.getCount());
            } else {
                McFriend.LOGGER.info("Боря: добыча — взял из сундука {}", take.getItem());
            }
        }
    }

    private void takeTree(BoryaEntity who, Container boxN) {
        boolean craftingTableExists = this.reachableTableHome(who, (ServerLevel)who.level(), who.home().home()) != null
            || WoodenThings.craftingTableInSack(who);
        int take = 0;

        label51:
        while (
            WoodenThings.inSack(who).inPlank()
                < WoodenThings.plankOnPrep(this.does, !craftingTableExists && !this.empty(), WoodenThings.inSack(who).stick())
                    + (this.empty() ? WoodenThings.plankOnPrepSet(who) : 0)
                    + this.plankWithTop()
        ) {
            int was = take;

            for (int i = 0; i < boxN.getContainerSize(); i++) {
                ItemStack s = boxN.getItem(i);
                if (WoodenThings.tree(s)) {
                    ItemStack one = s.split(1);
                    ItemStack remainder = who.stow(one);
                    if (remainder.isEmpty()) {
                        take++;
                        if (take == was) {
                            break label51;
                        }
                        continue label51;
                    }

                    s.grow(remainder.getCount());
                }
            }
            break;
        }

        McFriend.LOGGER.info("Боря: добыча — взял из сундука дерева {} шт., в мешке {}", take, WoodenThings.inSack(who));
        // Шёл за досками на набор с собой и не взял ни одной: тоже неудачная попытка, иначе он ходил бы к сундуку снова.
        if (take == 0 && this.empty()) {
            this.setLater(who, (ServerLevel)who.level(), who.level().getGameTime());
            McFriend.LOGGER.info("Боря: добыча — на набор с собой дерева не взял; 5 минут не собираю, пока дерева не прибавится");
        }
    }

    // Набор с собой не собрался: запомнить, сколько было дерева, и 5 минут его не собирать.
    private void setLater(BoryaEntity who, ServerLevel world3, long now2) {
        this.setLaterTo = now2 + SET_LATER;
        this.setLaterWood = SetWood.now(who, world3);
    }

    // Можно ли снова браться за набор с собой: пауза после неудачи прошла, или дерева в мешке или сундуках дома
    // стало другое число (дали доски, положили в сундук, взял сам) - тогда пробовать сразу.
    private boolean setMayTry(BoryaEntity who, ServerLevel world3) {
        if (this.setLaterWood == null) {
            return true;
        }
        if (world3.getGameTime() >= this.setLaterTo || !SetWood.now(who, world3).equals(this.setLaterWood)) {
            this.setLaterWood = null;
            return true;
        }
        return false;
    }

    // Вещь what за верстаком не вышла (null - не вышел сам верстак): 5 минут на вещи не пилить.
    private void toolsLater(BoryaEntity who, ServerLevel world3, WoodenThings.Product what) {
        this.toolsLaterTo = world3.getGameTime() + TOOLS_LATER;
        this.toolsLaterWood = ToolsWood.now(who, world3);
        this.toolsLaterWhat = what;
        McFriend.LOGGER.info("Боря: добыча — 5 минут на вещи не пилю, пока место в мешке или дерево не изменится");
    }

    // Можно ли снова пилить на вещи: пауза после неудачи прошла, или дерева либо свободных клеток стало другое число.
    private boolean toolsMayTry(BoryaEntity who, ServerLevel world3) {
        if (this.toolsLaterWood == null) {
            return true;
        }
        if (world3.getGameTime() >= this.toolsLaterTo || !ToolsWood.now(who, world3).equals(this.toolsLaterWood)) {
            this.toolsLaterWood = null;
            this.toolsLaterWhat = null;
            return true;
        }
        return false;
    }

    // Пока идёт пауза, из выбранных вещей остаются те, на которые доски и палки уже лежат в мешке.
    private void leaveWithoutSawing(
        BoryaEntity who, ServerLevel world3, HomeMemory.Home home, WoodenThings.Tree inSack
    ) {
        if (this.empty() || this.toolsMayTry(who, world3)) {
            return;
        }
        boolean craftingTableExists = WoodenThings.craftingTableInSack(who)
            || this.reachableTableHome(who, world3, home) != null;
        int planks = inSack.plank2() - (craftingTableExists ? 0 : 4);
        List<WoodenThings.Product> now = withoutSawing(this.queue(), this.toolsLaterWhat, planks, inSack.stick());
        this.does.retainAll(now);
        this.armorPiece.retainAll(now);
    }

    // Вещи по порядку, на которые хватает готовых досок и палок, кроме той, что уже не вышла (failed).
    static List<WoodenThings.Product> withoutSawing(
        List<WoodenThings.Product> what, WoodenThings.Product failed, int planks, int sticks
    ) {
        List<WoodenThings.Product> now = new ArrayList<>();
        int planksLeft = planks;
        int sticksLeft = sticks;
        for (WoodenThings.Product in : what) {
            int needPlanks = in instanceof WoodenThings.Order order ? order.plank2() : in.plankWithTop();
            int needSticks = in instanceof WoodenThings.Order order ? order.stick() : 0;
            boolean enough = (needPlanks == 0 || needPlanks <= planksLeft) && needSticks <= sticksLeft;
            if (enough && planksLeft >= 0 && !in.equals(failed)) {
                planksLeft -= needPlanks;
                sticksLeft -= needSticks;
                now.add(in);
            }
        }

        return now;
    }

    // Идти рубить себе дерево, только если мешок его примет и доскам из него будет место: есть свободная клетка,
    // либо начатая стопка брёвен и стопка досок, куда влезут ещё 4.
    static boolean tripFits(Container sack, int openSlots) {
        return tripFits(sack, openSlots, WoodenThings::log, WoodenThings::plank);
    }

    static boolean tripFits(Container sack, int openSlots, Predicate<ItemStack> log, Predicate<ItemStack> plank) {
        boolean logs = false;
        boolean planks = false;
        for (int i = 0; i < openSlots; i++) {
            ItemStack s = sack.getItem(i);
            if (s.isEmpty()) {
                return true;
            }
            int room = Box.roomInSlot(sack, i, s);
            logs |= log.test(s) && room > 0;
            planks |= plank.test(s) && room >= 4;
        }

        return logs && planks;
    }

    // Дерево и свободные клетки мешка, когда вещь за верстаком не вышла.
    private record ToolsWood(SetWood wood, int freeSlots) {
        static ToolsWood now(BoryaEntity who, ServerLevel world3) {
            int freeSlots = 0;
            for (int i = 0; i < BoryaSkills.bagSlots(); i++) {
                if (who.bag().getItem(i).isEmpty()) {
                    freeSlots++;
                }
            }

            return new ToolsWood(SetWood.now(who, world3), freeSlots);
        }
    }

    // Можно ли снова браться ставить верстак или печку: пауза после «некуда поставить» прошла, или рядом игрок (его он
    // спросит, куда поставить).
    private boolean placeMayTry(BoryaEntity who, ServerLevel world3) {
        if (this.placeLaterTo < 0L) {
            return true;
        }
        if (world3.getGameTime() >= this.placeLaterTo || WoodenThings.youNearby(who) != null) {
            this.placeLaterTo = -1L;
            return true;
        }
        return false;
    }

    // Дерево для набора с собой: в мешке, в сундуках дома и есть ли верстак в мешке.
    private record SetWood(WoodenThings.Tree bag, WoodenThings.Tree chests, boolean craftingTable) {
        static SetWood now(BoryaEntity who, ServerLevel world3) {
            return new SetWood(WoodenThings.inSack(who), WoodenThings.inChest(who, world3), WoodenThings.craftingTableInSack(who));
        }
    }

    private void placedTree(BoryaEntity who, Container boxN) {
        int howMany = SpareTree.of(who.bag()).moveInto(who.bag(), boxN);
        McFriend.LOGGER.info("Боря: добыча — положил в сундук дерева {} шт.", howMany);
    }

    private void takeStone(BoryaEntity who, Container boxN) {
        int take = 0;

        for (int i = 0; i < boxN.getContainerSize() && take < this.stoneMust; i++) {
            ItemStack s = boxN.getItem(i);
            if (WoodenThings.stone2(s)) {
                int n = Math.min(s.getCount(), this.stoneMust - take);
                ItemStack remainder = who.stow(s.split(n));
                take += n - remainder.getCount();
                if (!remainder.isEmpty()) {
                    s.grow(remainder.getCount());
                    break;
                }
            }
        }

        McFriend.LOGGER
            .info("Боря: добыча — взял из сундука камня {} (нужно было {}), у меня {}", new Object[]{take, this.stoneMust, WoodenThings.stoneByHim(who)});
    }

    private void craftingTable(BoryaEntity who, ServerLevel world3, long now2) {
        WoodStock z2 = who.stockTree();
        HomeMemory.Home home = who.home().home();
        switch (this.places) {
            case WITH_DOES:
                if (this.placesFurnace
                    ? !Furnace.inSack(who) && !Furnace.withDoes(who, world3)
                    : !WoodenThings.craftingTableInSack(who) && !WoodenThings.withDoesCraftingTable(who, world3)) {
                    McFriend.LOGGER.info("Боря: добыча — {}", this.placesFurnace ? "на печку не хватило булыжника" : "на верстак не хватило досок");
                    if (!this.placesFurnace) {
                        this.toolsLater(who, world3, null);
                    }

                    this.ended = true;
                    return;
                }

                this.places = MakesThings.Places.DECISION;
                break;
            case DECISION:
                if (home == null) {
                    this.whereTo = WoodenThings.whereSetDown(world3, who, who.blockPosition());
                    this.temporary = true;
                    this.places = MakesThings.Places.SET_DOWN;
                } else if ((this.you = WoodenThings.youNearby(who)) != null) {
                    this.places = MakesThings.Places.TOWARD_YOU_DAT;
                    this.stepWith = now2;
                } else {
                    this.whereTo = this.onPrepStreet(who, world3, home);
                    this.places = MakesThings.Places.GO;
                    this.stepWith = now2;
                }

                if (this.places != MakesThings.Places.TOWARD_YOU_DAT && this.whereTo == null) {
                    McFriend.LOGGER.info("Боря: добыча — некуда поставить {}; 5 минут не пробую, если рядом нет игрока", this.placesFurnace ? "печку" : "верстак");
                    this.placeLaterTo = now2 + PLACE_LATER;
                    this.ended = true;
                }
                break;
            case TOWARD_YOU_DAT:
                if (this.you != null && this.you.isAlive() && !(this.you.distanceTo(who) > 32.0)) {
                    if (!this.alongWillReach(who, world3, this.you.blockPosition(), 3.5)) {
                        if (now2 - this.stepWith > 1200L) {
                            this.ended = true;
                        }

                        return;
                    }

                    who.stop();
                    this.trip = -1;
                    z2.question = "верстак";
                    z2.answer = "";
                    this.waitTo = now2 + 1200L;
                    Remark.say2(who, this.placesFurnace ? Lines.FURNACE_WHERE : Lines.CRAFTING_TABLE_WHERE, this);
                    McFriend.LOGGER.info("Боря: добыча — спрашиваю, где поставить {}", this.placesFurnace ? "печку" : "верстак");
                    this.places = MakesThings.Places.WAIT_ANSWER;
                    break;
                }

                this.places = MakesThings.Places.DECISION;
                this.you = null;
                this.whereTo = this.onPrepStreet(who, world3, home);
                this.places = this.whereTo != null ? MakesThings.Places.GO : MakesThings.Places.DECISION;
                if (this.whereTo == null) {
                    McFriend.LOGGER.info("Боря: добыча — тебя рядом нет, а {} поставить некуда; 5 минут не пробую", this.placesFurnace ? "печку" : "верстак");
                    this.placeLaterTo = now2 + PLACE_LATER;
                    this.ended = true;
                }

                return;
            case WAIT_ANSWER:
                if (this.you != null) {
                    Gaze.eye3(who, this.you.getEyePosition());
                }

                if ("покажу".equals(z2.answer) && this.you != null) {
                    z2.question = "";
                    z2.answer = "";
                    z2.waitShow(this.you.getUUID());
                    this.show(this.you, true);
                    this.waitTo = now2 + 1200L;
                    who.answer2(this.placesFurnace ? Lines.FURNACE_SHOW : Lines.CRAFTING_TABLE_SHOW, this.you);
                    this.you.displayClientMessage(Component.translatable(this.placesFurnace ? "mcfriend.furnace.show" : "mcfriend.table.show"), true);
                    this.places = MakesThings.Places.WAIT_SHOW;
                    McFriend.LOGGER.info("Боря: добыча — «Сейчас покажу»: жду твой щелчок по блоку");
                    return;
                }

                boolean where = "где хочешь".equals(z2.answer);
                if (where || now2 > this.waitTo) {
                    z2.question = "";
                    z2.answer = "";
                    if (where && this.you != null) {
                        who.answer2(this.placesFurnace ? Lines.FURNACE_WHERE_WANTED : Lines.CRAFTING_TABLE_WHERE_WANTED, this.you);
                    }

                    this.whereTo = this.byOneself(who, world3, home);
                    this.byYouDat = this.you != null;
                    this.places = this.whereTo != null ? MakesThings.Places.GO : MakesThings.Places.DECISION;
                    this.stepWith = now2;
                    McFriend.LOGGER.info("Боря: добыча — {}: ставлю у себя {}", where ? "«Ставь где хочешь»" : "ответа нет", this.whereTo);
                    if (this.whereTo == null) {
                        this.ended = true;
                    }
                }
                break;
            case WAIT_SHOW:
                BlockPos show2 = z2.show2();
                if (this.you != null) {
                    Gaze.eye3(who, this.you.getEyePosition());
                }

                if (show2 != null) {
                    z2.showEnded();
                    this.show(this.you, false);
                    this.whereTo = show2;
                    this.shownBy = this.you == null ? null : this.you.getUUID();
                    this.byYouDat = true;
                    this.places = MakesThings.Places.GO;
                    this.stepWith = now2;
                    McFriend.LOGGER.info("Боря: добыча — ты показал место верстаку {}", show2.toShortString());
                } else if (now2 > this.waitTo) {
                    z2.showEnded();
                    this.show(this.you, false);
                    this.whereTo = this.byOneself(who, world3, home);
                    this.byYouDat = this.you != null;
                    this.places = this.whereTo != null ? MakesThings.Places.GO : MakesThings.Places.DECISION;
                    this.stepWith = now2;
                    if (this.whereTo == null) {
                        this.ended = true;
                    }
                }
                break;
            case GO:
                if (this.alongWillReach(who, world3, this.whereTo, 2.5)) {
                    who.stop();
                    this.trip = -1;
                    this.places = MakesThings.Places.SET_DOWN;
                } else if (now2 - this.stepWith > 1200L || this.notLeftPlace >= 3) {
                    McFriend.LOGGER.info("Боря: добыча — до места верстака {} не дошёл", this.whereTo.toShortString());
                    this.ended = true;
                }
                break;
            case SET_DOWN:
                if (this.whereTo == null || !WoodenThings.maySetDown(world3, who, this.whereTo)) {
                    if (this.shownBy != null) {
                        // Показанное место не годится: другое он выбирает сам, со следующего тика - со своими правами.
                        this.shownBy = null;
                        return;
                    }

                    this.whereTo = WoodenThings.whereSetDown(world3, who, this.whereTo != null ? this.whereTo : who.blockPosition());
                }

                Gaze.eye3(who, this.whereTo == null ? who.getEyePosition() : Vec3.atCenterOf(this.whereTo));
                if (this.placesFurnace) {
                    if (this.whereTo != null && Furnace.setDown2(who, world3, this.whereTo)) {
                        who.stockIron().furnace(this.whereTo, home != null && !BoryaBed.inHome(home, this.whereTo));
                        McFriend.LOGGER.info("Боря: добыча — поставил печку {}{}", this.whereTo.toShortString(), who.stockIron().street() ? " на улице" : "");
                        if (this.byYouDat && this.you != null && this.you.distanceTo(who) <= 16.0) {
                            who.answer2(Lines.FURNACE_SET_DOWN, this.you);
                        }

                        this.ended = true;
                        return;
                    }

                    McFriend.LOGGER.info("Боря: добыча — печку поставить не вышло");
                    this.ended = true;
                    return;
                }

                if (this.whereTo == null || !WoodenThings.setDownCraftingTable(who, world3, this.whereTo)) {
                    McFriend.LOGGER.info("Боря: добыча — верстак поставить не вышло");
                    this.ended = true;
                    return;
                }

                this.craftingTable = this.whereTo;
                McFriend.LOGGER.info("Боря: добыча — поставил верстак {}{}", this.whereTo.toShortString(), this.temporary ? " на время" : "");
                if (home != null && !BoryaBed.inHome(home, this.whereTo)) {
                    z2.streetCraftingTable(this.whereTo);
                }

                if (!this.temporary && this.byYouDat && this.you != null && this.you.distanceTo(who) <= 16.0) {
                    who.answer2(Lines.CRAFTING_TABLE_SET_DOWN, this.you);
                }

                this.step2 = MakesThings.Step.MAKES;
                this.workshop = new Workshop(this.craftingTable, this.queue());
        }
    }

    private void show(Player you, boolean on) {
        if (you instanceof ServerPlayer player && Platform.get().canSend(player, CraftingTableShow.TYPE)) {
            Platform.get().sendToPlayer(player, new CraftingTableShow(on, this.placesFurnace));
        }
    }

    private BlockPos byOneself(BoryaEntity who, ServerLevel world3, HomeMemory.Home home) {
        BlockPos bed = who.bed().where();
        if (bed != null) {
            BlockPos by = WoodenThings.whereSetDown(world3, who, bed);
            if (by != null && (home == null || BoryaBed.inHome(home, by))) {
                return by;
            }
        }

        return WoodenThings.whereSetDown(world3, who, who.blockPosition());
    }

    private BlockPos onPrepStreet(BoryaEntity who, ServerLevel world3, HomeMemory.Home home) {
        if (home == null) {
            return WoodenThings.whereSetDown(world3, who, who.blockPosition());
        }

        BlockPos best = null;
        double better = Double.MAX_VALUE;
        int cx = (int)Math.floor(home.x());
        int cz = (int)Math.floor(home.z());

        for (int dx = -16; dx <= 16; dx++) {
            for (int dz = -16; dz <= 16; dz++) {
                double offFromEdge = BlockStock.offFromEdgeHome(home, cx + dx + 0.5, cz + dz + 0.5);
                if (!(offFromEdge < 2.0) && !(offFromEdge > 6.0)) {
                    for (int y = home.lower() - 2; y <= home.lower() + 2; y++) {
                        BlockPos p = new BlockPos(cx + dx, y, cz + dz);
                        double d3 = p.distToCenterSqr(who.position());
                        if (d3 < better && !BoryaBed.inHome(home, p) && WoodenThings.maySetDown(world3, who, p) && world3.canSeeSky(p)) {
                            better = d3;
                            best = p.immutable();
                        }
                    }
                }
            }
        }

        return best;
    }

    public static InteractionResult click(Player player, Level level, InteractionHand hand, BlockHitResult whereTo) {
        if (!level.isClientSide() && level instanceof ServerLevel world3 && hand == InteractionHand.MAIN_HAND) {
            for (BoryaEntity b : world3.getEntitiesOfClass(BoryaEntity.class, player.getBoundingBox().inflate(64.0))) {
                if (b.stockTree().waitShow2(player.getUUID())) {
                    BlockPos cell = world3.getBlockState(whereTo.getBlockPos()).canBeReplaced() ? whereTo.getBlockPos() : whereTo.getBlockPos().relative(whereTo.getDirection());
                    if (!WoodenThings.maySetDown(world3, b, cell)) {
                        player.displayClientMessage(Component.translatable(b.stockIron().placesFurnace ? "mcfriend.furnace.cant" : "mcfriend.table.cant"), true);
                        return InteractionResult.SUCCESS;
                    }

                    b.stockTree().show(cell);
                    player.displayClientMessage(Component.translatable(b.stockIron().placesFurnace ? "mcfriend.furnace.shown" : "mcfriend.table.shown"), true);
                    return InteractionResult.SUCCESS;
                }
            }

            return InteractionResult.PASS;
        } else {
            return InteractionResult.PASS;
        }
    }

    private boolean empty() {
        return this.does.isEmpty() && this.armorPiece.isEmpty();
    }

    private int plankWithTop() {
        return this.armorPiece.stream().mapToInt(IronThings.ArmorPiece::plankWithTop).sum();
    }

    private List<WoodenThings.Product> queue() {
        List<WoodenThings.Product> all = new ArrayList<>();

        for (WoodenThings.Order z2 : this.does) {
            if (z2.thing2() != WoodenThings.Thing.SHOVEL && z2.thing2() != WoodenThings.Thing.HOE) {
                all.add(z2);
            }
        }

        all.addAll(this.armorPiece);

        for (WoodenThings.Order z2 : this.does) {
            if (z2.thing2() == WoodenThings.Thing.SHOVEL || z2.thing2() == WoodenThings.Thing.HOE) {
                all.add(z2);
            }
        }

        return all;
    }

    private MakesThings.Step ironUrgent(BoryaEntity who, ServerLevel world3) {
        IronStock emph = who.stockIron();
        if (emph.debt() > 0) {
            Player who2 = emph.debt2(world3);
            if (who2 != null && who2.isAlive() && who2.distanceTo(who) <= 16.0 && who.hasLineOfSight(who2)) {
                return MakesThings.Step.RETURN;
            }
        }

        BlockPos broke = emph.broke();
        return broke != null && world3.isLoaded(broke) && broke.distSqr(who.blockPosition()) <= 2304.0 ? MakesThings.Step.UNDER_BACK : null;
    }

    // За деревом, железом или топливом к сундуку идти, только если мешок примет такой стек: с полным мешком
    // он брал из сундука 0 и через 2 с шёл снова.
    private static boolean bagTakes(BoryaEntity who, ItemStack s) {
        return who.bag() instanceof BoryaSack sack && sack.canAddItem(s);
    }

    // Примет ли мешок сделанную вещь made, если на неё уйдут howMany штук spent: место есть уже сейчас или
    // освободится, когда takeOut (тот же порядок клеток) выберет стек целиком.
    static boolean bagTakesAfter(BoryaEntity who, ItemStack made, Predicate<ItemStack> spent, int howMany) {
        if (!(who.bag() instanceof BoryaSack sack)) {
            return false;
        }

        if (sack.canAddItem(made)) {
            return true;
        }

        int remained = howMany;
        for (int i = 0; i < sack.getContainerSize() && remained > 0; i++) {
            ItemStack s = sack.getItem(i);
            if (spent.test(s)) {
                int take = Math.min(remained, s.getCount());
                remained -= take;
                if (take == s.getCount() && BoryaSack.availableSlot(i) && BoryaSack.fit(i, made)) {
                    return true;
                }
            }
        }

        return false;
    }

    private static boolean underRain(BoryaEntity who, ServerLevel world3, HomeMemory.Home home, BlockPos furnace) {
        return Wood.rain(world3, who) && !BoryaBed.inHome(home, furnace) && world3.canSeeSky(furnace.above());
    }

    // К печке за готовыми слитками идти, только если мешок их примет: с полным мешком он брал «0 слитков»
    // и через 2 с шёл снова.
    private static boolean ingotNowhere(BoryaEntity who, Container furnace2, IronStock emph) {
        return Math.min(Furnace.ingot(furnace2), emph.myInFurnace()) > 0 && !bagTakes(who, new ItemStack(Items.IRON_INGOT));
    }

    static int smelter3(IronThings.Spread r2) {
        return Math.min(Math.max(0, r2.onPrepGoals - r2.ingot - r2.inFurnace), r2.raw);
    }

    private MakesThings.Step iron(BoryaEntity who, ServerLevel world3, IronThings.Spread r2, HomeMemory.Home home) {
        if (home == null) {
            return null;
        }

        int atHim = r2.ingot + r2.raw + r2.inFurnace;
        if (r2.inChest > 0 && atHim < r2.onPrepGoals) {
            BlockPos with = WoodenThings.chestWith(who, world3, s -> IronThings.iron(s) && bagTakes(who, s), this.chestNoRoad(world3));
            if (with != null) {
                this.chest = with;
                this.ironMust = r2.onPrepGoals - atHim;
                return MakesThings.Step.IRON;
            }
        }

        int smelter3 = smelter3(r2);
        if (smelter3 <= 0
            || Furnace.waits(who, world3)
            || who.stockIron().deadWaits(who, world3, this.chestNoRoad(world3))) {
            return null;
        }

        BlockPos furnace = Furnace.choice(who, world3, BlockPos.containing(home.x(), home.lower(), home.z()));
        if (furnace == null) {
            return this.furnacePlaces(who, world3);
        }

        if (underRain(who, world3, home, furnace)) {
            return null;
        }

        Container furnace2 = Furnace.there(world3, furnace);
        // Слот занят тем, что не горит, - за углём к сундуку не идти: положить его будет некуда.
        if (furnace2 != null
            && Furnace.fire(world3, furnace2) < (Furnace.ore(furnace2) + smelter3) * 200
            && !Furnace.existsThanHeatIt(who)
            && Furnace.takesFuel(furnace2)) {
            BlockPos with = WoodenThings.chestWith(who, world3, s -> Furnace.fuel(s) && bagTakes(who, s), this.chestNoRoad(world3));
            if (with == null) {
                return null;
            }

            this.chest = with;
            this.ironMust = smelter3;
            return MakesThings.Step.FUEL;
        } else {
            this.furnace = furnace;
            return MakesThings.Step.SMELTER;
        }
    }

    private MakesThings.Step furnacePlaces(BoryaEntity who, ServerLevel world3) {
        // Печку делать, только если мешок её примет: с полным мешком она падала на землю, «печку поставить не
        // вышло», и через минуту он делал новую из следующих 8 булыжников.
        if (!Furnace.inSack(who) && !bagTakesAfter(who, new ItemStack(Items.FURNACE), WoodenThings::stone2, 8)) {
            return null;
        }

        if (!Furnace.inSack(who) && WoodenThings.stoneByHim(who) < 8) {
            BlockPos withStone = WoodenThings.chestWith(who, world3, s -> WoodenThings.stone2(s) && bagTakes(who, s), this.chestNoRoad(world3));
            if (withStone != null) {
                this.chest = withStone;
                this.stoneMust = 8 - WoodenThings.stoneByHim(who);
                return MakesThings.Step.STONE;
            } else {
                Player you = WoodenThings.youNearby(who);
                return !who.stockIron().askedStone2() && you != null && who.hasLineOfSight(you) ? MakesThings.Step.FURNACE_STONE : null;
            }
        } else {
            return this.placeMayTry(who, world3) ? MakesThings.Step.FURNACE : null;
        }
    }

    private MakesThings.Step ironThen(BoryaEntity who, ServerLevel world3, IronThings.Spread r2, HomeMemory.Home home) {
        IronStock emph = who.stockIron();
        if (emph.smelter2() != null
            && home != null
            && world3.isLoaded(emph.smelter2())
            && !emph.deadWaits(who, world3, this.chestNoRoad(world3))) {
            Container furnace2 = Furnace.there(world3, emph.smelter2());
            if (furnace2 != null && !underRain(who, world3, home, emph.smelter2()) && !ingotNowhere(who, furnace2, emph)) {
                boolean READY = Math.min(Furnace.ingot(furnace2), emph.myInFurnace()) > 0;
                if (READY || Furnace.fire(world3, furnace2) > 0 || Furnace.existsThanHeatIt(who) || emph.fuelTookAway() > 0) {
                    this.furnace = emph.smelter2();
                    return MakesThings.Step.SMELTER;
                }

                BlockPos with = Furnace.takesFuel(furnace2)
                    ? WoodenThings.chestWith(who, world3, s -> Furnace.fuel(s) && bagTakes(who, s), this.chestNoRoad(world3))
                    : null;
                if (with != null) {
                    this.chest = with;
                    this.ironMust = Math.max(1, Furnace.ore(furnace2));
                    return MakesThings.Step.FUEL;
                }
            }
        }

        if (emph.street() && emph.smelter2() == null && home != null) {
            BlockPos own2 = emph.furnace();
            if (world3.isLoaded(own2) && Furnace.there(world3, own2) != null && own2.distSqr(who.blockPosition()) <= 1024.0) {
                BlockPos other = Furnace.freeNearby(world3, BlockPos.containing(home.x(), home.lower(), home.z()), own2);
                if (other != null && BoryaBed.inHome(home, other)) {
                    this.furnace = own2;
                    return MakesThings.Step.STREET;
                }
            }
        }

        if (r2.notGrip() > 0 && !emph.asked2()) {
            Player you = WoodenThings.youNearby(who);
            if (you != null && who.hasLineOfSight(you)) {
                return MakesThings.Step.IRON_GIVE;
            }
        }

        return null;
    }

    private void smelter2(BoryaEntity who, ServerLevel world3) {
        if (this.smelter == null || this.smelter.tick(who, world3, this)) {
            this.smelter = null;
            who.stockIron().check(who, world3);
            MakesThings.Step urgent = this.ironUrgent(who, world3);
            if (urgent != null) {
                this.step2 = urgent;
                this.askedReturn = false;
                this.willSayBroke = false;
                this.stepWith = world3.getGameTime();
                this.trip = -1;
                this.sentOff = null;
                this.notLeftPlace = 0;
                McFriend.LOGGER.info("Боря: добыча — {} сразу, от печки", urgent);
                return;
            }

            this.ended = true;
        }
    }

    private void asked(BoryaEntity who, ServerLevel world3, long now2, ResourceLocation kind, Runnable noteDown, String what) {
        Player you = WoodenThings.youNearby(who);
        if (you != null && who.hasLineOfSight(you)) {
            if (!this.alongWillReach(who, world3, you.blockPosition(), 3.5)) {
                if (now2 - this.stepWith > 1200L) {
                    this.ended = true;
                }
            } else {
                who.stop();
                this.trip = -1;
                IronThings.Spread r2 = kind.equals(Lines.IRON_GIVE) ? IronThings.countUp(who, world3) : null;
                who.answer2(kind, you, r2 != null && r2.all2() <= 0 ? Set.of("железа нет") : Set.of());
                noteDown.run();
                McFriend.LOGGER.info("Боря: железо — попросил у тебя {}{}", what, r2 == null ? "" : ", своего железа " + r2.all2() + ", нужно " + r2.need);
                this.ended = true;
            }
        } else {
            this.ended = true;
        }
    }

    private void returnName(BoryaEntity who, ServerLevel world3, long now2) {
        IronStock emph = who.stockIron();
        if (emph.debt() <= 0) {
            if (this.askedReturn && this.you != null) {
                who.answer2(Lines.FURNACE_RETURN, this.you);
                McFriend.LOGGER.info("Боря: железо — ты вернул, спасибо");
            }

            this.ended = true;
        } else {
            Player who2 = emph.debt2(world3);
            if (who2 == null || !who2.isAlive()) {
                this.ended = true;
            } else if (this.askedReturn) {
                Gaze.eye3(who, who2.getEyePosition());
                if (now2 > this.waitTo) {
                    emph.punish(who, world3, who2 instanceof ServerPlayer player ? player : null);
                    this.ended = true;
                }
            } else {
                boolean nearby = who2.distanceTo(who) <= 6.0 && who.hasLineOfSight(who2);
                if (!nearby && !this.alongWillReach(who, world3, who2.blockPosition(), 3.5)) {
                    if (now2 - this.stepWith > 1200L || who2.distanceTo(who) > 32.0) {
                        this.ended = true;
                    }
                } else {
                    who.stop();
                    this.trip = -1;
                    this.you = who2;
                    this.askedReturn = true;
                    this.waitTo = now2 + 200L;
                    who.answer2(emph.phraseReturn(), who2);
                    McFriend.LOGGER.info("Боря: железо — прошу вернуть: {} {}, жду {} с", new Object[]{emph.debt(), emph.debtWhat(), 10});
                }
            }
        }
    }

    private void underBack(BoryaEntity who, ServerLevel world3, long now2) {
        IronStock emph = who.stockIron();
        BlockPos where = emph.broke();
        if (where == null) {
            this.ended = true;
        } else if (this.alongWillReach(who, world3, WoodenThings.whereGettingUp(world3, who, where), 1.6)) {
            who.stop();
            this.trip = -1;
            if (!this.willSayBroke) {
                this.willSayBroke = true;
                Player who2 = emph.brokeWho(world3);
                if (who2 != null && who2.isAlive() && who2.distanceTo(who) <= 16.0 && who.hasLineOfSight(who2)) {
                    who.answer2(Lines.FURNACE_BROKE, who2);
                    return;
                }
            }

            Gaze.eye3(who, Vec3.atCenterOf(where));
            who.swing(InteractionHand.MAIN_HAND);
            emph.underBackWithGround(who, world3);
            this.ended = true;
        } else {
            if (now2 - this.stepWith > 1200L || this.notLeftPlace >= 3) {
                McFriend.LOGGER.info("Боря: железо — до сломанной печки {} не дошёл", where.toShortString());
                emph.brokeForgets();
                this.ended = true;
            }
        }
    }

    private void streetFurnace(BoryaEntity who, ServerLevel world3, long now2) {
        IronStock emph = who.stockIron();
        if (this.furnace != null && AnyFurnace.locked(world3, this.furnace)) {
            // Заперли, пока шёл: печка его, заберёт потом.
            this.ended = true;
        } else if (this.furnace == null || Furnace.there(world3, this.furnace) == null) {
            emph.furnace(null, false);
            this.ended = true;
        } else if (this.alongWillReach(who, world3, this.furnace, 2.5)) {
            who.stop();
            this.trip = -1;
            Gaze.eye3(who, Vec3.atCenterOf(this.furnace));
            if (Furnace.tookAway(who, world3, this.furnace)) {
                McFriend.LOGGER.info("Боря: железо — забрал свою печку с улицы {}", this.furnace.toShortString());
            }

            emph.furnace(null, false);
            this.ended = true;
        } else {
            if (now2 - this.stepWith > 1200L || this.notLeftPlace >= 3) {
                this.ended = true;
            }
        }
    }

    private void takeIron(BoryaEntity who, Container boxN) {
        int take = 0;

        for (int circle = 0; circle < 2 && take < this.ironMust; circle++) {
            for (int i = 0; i < boxN.getContainerSize() && take < this.ironMust; i++) {
                ItemStack s = boxN.getItem(i);
                if (circle == 0 ? IronThings.ingot(s) : IronThings.raw(s)) {
                    int n = Math.min(s.getCount(), this.ironMust - take);
                    ItemStack remainder = who.stow(s.split(n));
                    take += n - remainder.getCount();
                    if (!remainder.isEmpty()) {
                        s.grow(remainder.getCount());
                        circle = 2;
                        break;
                    }
                }
            }
        }

        int coal = this.takeCoal(who, boxN, IronThings.cornerOnPrep(IronThings.rawByHim(who)) - IronThings.cornerByHim(who));
        who.stockIron().recount();
        McFriend.LOGGER
            .info(
                "Боря: железо — взял из сундука железа {} (нужно было {}), угля {}; у меня слитков {}, сырья {}",
                new Object[]{take, this.ironMust, coal, IronThings.ingotByHim(who), IronThings.rawByHim(who)}
            );
    }

    private int takeCoal(BoryaEntity who, Container boxN, int must) {
        int take = 0;

        for (int i = 0; i < boxN.getContainerSize() && take < must; i++) {
            ItemStack s = boxN.getItem(i);
            if (IronThings.coal(s)) {
                int n = Math.min(s.getCount(), must - take);
                ItemStack remainder = who.stow(s.split(n));
                take += n - remainder.getCount();
                if (!remainder.isEmpty()) {
                    s.grow(remainder.getCount());
                    break;
                }
            }
        }

        return take;
    }

    private void takeFuel(BoryaEntity who, Container boxN) {
        int coal = this.takeCoal(who, boxN, IronThings.cornerOnPrep(this.ironMust) - IronThings.cornerByHim(who));
        int tree = 0;
        if (IronThings.cornerByHim(who) <= 0) {
            int plank2 = IronThings.plankOnPrepSmelter(this.ironMust);

            for (int i = 0; i < boxN.getContainerSize() && Furnace.woodFuel(who) < plank2; i++) {
                for (ItemStack s = boxN.getItem(i);
                    !s.isEmpty() && (Furnace.logBurns(s) || Furnace.plankBurns(s)) && Furnace.woodFuel(who) < plank2;
                    tree++
                ) {
                    ItemStack remainder = who.stow(s.split(1));
                    if (!remainder.isEmpty()) {
                        s.grow(remainder.getCount());
                        i = boxN.getContainerSize();
                        break;
                    }
                }
            }
        }

        McFriend.LOGGER.info("Боря: железо — взял из сундука топливо: угля {}, дерева {} (на {} руды)", new Object[]{coal, tree, this.ironMust});
    }

    private void makes(BoryaEntity who, ServerLevel world3) {
        if (this.workshop == null) {
            this.ended = true;
        } else if (this.workshop.tick(who, world3, this)) {
            McFriend.LOGGER
                .info(
                    "Боря: добыча — за верстаком {}: сделал {}{}",
                    new Object[]{this.workshop.step2(), this.workshop.made, this.workshop.whySo.isEmpty() ? "" : ", " + this.workshop.whySo}
                );
            if (this.workshop.notReached && this.craftingTable != null) {
                this.tableNoRoad = this.craftingTable.immutable();
                this.tableNoRoadTo = world3.getGameTime() + TABLE_NO_ROAD;
                McFriend.LOGGER.info("Боря: добыча — к верстаку {} дороги нет, 5 минут его не беру", this.tableNoRoad.toShortString());
            }

            if (this.temporary && this.craftingTable != null) {
                WoodenThings.tookAwayCraftingTable(who, world3, this.craftingTable);
                this.temporary = false;
            }

            // После снятого верстака: он вернулся в мешок и занял клетку.
            if (this.workshop.notEnough && this.workshop.made.isEmpty()) {
                this.toolsLater(who, world3, this.workshop.now2());
            }

            this.workshop = null;
            this.ended = true;
        }
    }

    private void trip(BoryaEntity who, ServerLevel world3) {
        HomeMemory.Home home = who.home().home();
        List<WoodenThings.Order> need2 = WoodenThings.onPrepTree(who, world3);
        WoodenThings.Tree exists = WoodenThings.own(who, world3, 0);
        int log = Math.max(1, WoodenThings.logOneself(who, world3, need2, 0));
        BlockPos fromWhere = home == null ? who.blockPosition() : BlockPos.containing(home.x(), home.lower(), home.z());
        Request r2 = new Request(who.getUUID(), fromWhere);
        r2.oneself = true;
        r2.howMany = log;
        r2.changesWas = who.stockTree().changes();
        who.firewood(r2);
        r2.goFromWhere = who.position();
        McFriend.LOGGER.info("Боря: добыча — иду за деревом себе: {} брёвен (нужно {}, есть досок {})", new Object[]{log, need2, exists.inPlank()});
        this.ended = true;
    }

    private void asked3(BoryaEntity who, ServerLevel world3, long now2) {
        Player you = WoodenThings.youNearby(who);
        if (you == null) {
            this.ended = true;
        } else if (!this.alongWillReach(who, world3, you.blockPosition(), 3.5)) {
            if (now2 - this.stepWith > 1200L) {
                this.ended = true;
            }
        } else {
            who.stop();
            this.trip = -1;
            who.answer2(Lines.TOOL_SHORT_TREE_NO, you);
            who.stockTree().askedTree();
            McFriend.LOGGER.info("Боря: добыча — деревьев нет, попросил у тебя дерево");
            this.ended = true;
        }
    }

    private void askedStone(BoryaEntity who, ServerLevel world3, long now2) {
        Player you = WoodenThings.youNearby(who);
        if (you != null && who.hasLineOfSight(you)) {
            if (!this.alongWillReach(who, world3, you.blockPosition(), 3.5)) {
                if (now2 - this.stepWith > 1200L) {
                    this.ended = true;
                }
            } else {
                who.stop();
                this.trip = -1;
                who.answer2(Lines.STONE_GIVE, you);
                who.stockTree().askedStone();
                McFriend.LOGGER.info("Боря: добыча — {}: попросил у тебя булыжник", Pickaxe.tierPickaxe() < 1 ? "навыка кирки нет" : "камня рядом нет");
                this.ended = true;
            }
        } else {
            this.ended = true;
        }
    }

    private void street(BoryaEntity who, ServerLevel world3, long now2) {
        if (this.craftingTable == null || !world3.getBlockState(this.craftingTable).is(Blocks.CRAFTING_TABLE)) {
            who.stockTree().streetCraftingTable(null);
            this.ended = true;
        } else if (this.alongWillReach(who, world3, this.craftingTable, 2.5)) {
            who.stop();
            this.trip = -1;
            Gaze.eye3(who, Vec3.atCenterOf(this.craftingTable));
            WoodenThings.tookAwayCraftingTable(who, world3, this.craftingTable);
            who.stockTree().streetCraftingTable(null);
            McFriend.LOGGER.info("Боря: добыча — забрал свой верстак с улицы {}", this.craftingTable.toShortString());
            this.ended = true;
        } else {
            if (now2 - this.stepWith > 1200L || this.notLeftPlace >= 3) {
                this.ended = true;
            }
        }
    }

    private boolean alongWillReach(BoryaEntity who, ServerLevel world3, BlockPos whereTo, double nearest) {
        double dx = who.getX() - (whereTo.getX() + 0.5);
        double dz = who.getZ() - (whereTo.getZ() + 0.5);
        if (Math.hypot(dx, dz) <= nearest && Math.abs(who.getY() - whereTo.getY()) < 2.5) {
            return true;
        }

        long now2 = world3.getGameTime();
        boolean go2 = this.trip >= 0 && who.trip() == this.trip;
        boolean went = this.sentOff == null || this.sentOff.distSqr(whereTo) > 9.0;
        if ((!go2 || went) && now2 >= this.goNotEarly) {
            who.swimming(true);
            if (who.sendTo(whereTo)) {
                this.trip = who.trip();
                this.sentOff = whereTo;
            } else {
                this.notLeftPlace++;
            }

            this.goNotEarly = now2 + 20L;
        }

        return false;
    }

    private enum Places {
        WITH_DOES,
        DECISION,
        TOWARD_YOU_DAT,
        WAIT_ANSWER,
        WAIT_SHOW,
        GO,
        SET_DOWN;
    }

    enum Step {
        READY,
        TREE,
        CRAFTING_TABLE,
        MAKES,
        EXCESS,
        TRIP,
        ASKED,
        STREET2,
        STONE,
        STONE_GIVE,
        SET,
        DIG_STONE,
        IRON,
        FUEL,
        IRON_GIVE,
        FURNACE,
        SMELTER,
        RETURN,
        UNDER_BACK,
        STREET,
        FURNACE_STONE;
    }
}
