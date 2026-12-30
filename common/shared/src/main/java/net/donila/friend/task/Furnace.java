package net.donila.friend.task;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.function.Predicate;
import net.donila.friend.McFriend;
import net.donila.friend.box.Box;
import net.donila.friend.drop.Toss;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.BoryaSack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gameevent.GameEvent.Context;
import net.minecraft.world.phys.Vec3;

public final class Furnace {
    public static final int FAR = 32;
    public static final int COBBLE = 8;
    static final int ENTRANCE = 0;
    static final int FUEL = 1;
    static final int EXIT = 2;
    static final int COAL_BURNS = 1600;
    static final int PLANK_BURNS = 300;
    private static final Map<BlockPos, Furnace.Broke> BROKE = new HashMap<>();

    private Furnace() {
    }

    // Сколько ещё item влезет в слот печки, где пусто или лежит то же. Предел - и предмета, и самой печки: у модовой он
    // может быть меньше, а setItem сверх него обрезает стопку.
    static int room(Container furnace2, int slot, Item item) {
        int most = Math.min(new ItemStack(item).getMaxStackSize(), furnace2.getMaxStackSize());
        return most - furnace2.getItem(slot).getCount();
    }

    // Топливо в неё положить можно - сейчас или когда прогорит то, что там лежит. Нельзя, если слот занят тем, что не
    // горит (ведро от лавы): сам он его не вынимает, и плавка встала бы. Но пока огня в ней хватает на полную закладку,
    // топливо и не нужно. Вход у свободной печки пуст, там место есть.
    static boolean takesFuel(Container furnace2) {
        ItemStack firebox = furnace2.getItem(FUEL);
        if (firebox.isEmpty()) {
            return furnace2.canPlaceItem(FUEL, new ItemStack(Items.COAL)) && room(furnace2, FUEL, Items.COAL) > 0;
        }

        return AbstractFurnaceBlockEntity.isFuel(firebox) || lastsFullBatch(FurnaceWork.fire(furnace2));
    }

    static boolean lastsFullBatch(int fire) {
        return fire >= Smelting.BATCH * FurnaceWork.PER_ITEM;
    }

    // Примет ли слот топлива прямо сейчас уголь или доски - то, чем топит он сам (heatIt).
    static boolean fuelFits(Container furnace2) {
        ItemStack firebox = furnace2.getItem(FUEL);
        if (firebox.isEmpty()) {
            return furnace2.canPlaceItem(FUEL, new ItemStack(Items.COAL));
        }

        return (IronThings.coal(firebox) || plankBurns(firebox)) && room(furnace2, FUEL, firebox.getItem()) > 0;
    }

    static boolean bagTakesIngot(BoryaEntity who) {
        return who.bag() instanceof BoryaSack sack && sack.canAddItem(new ItemStack(Items.IRON_INGOT));
    }

    // Печка для железа: обычная или модовая, если плавит как обычная (AnyFurnace).
    static Container there(ServerLevel world3, BlockPos p) {
        return AnyFurnace.at(world3, p, RecipeType.SMELTING);
    }

    // Она же, но и запертая: только посмотреть, на месте ли и что в ней.
    static Container look(ServerLevel world3, BlockPos p) {
        return AnyFurnace.look(world3, p, RecipeType.SMELTING);
    }

    // Плавка идёт, но её печка заперта или в незагруженном чанке: подождать её, другую не искать и не ставить.
    static boolean waits(BoryaEntity who, ServerLevel world3) {
        BlockPos smelter = who.stockIron().smelter2();
        return smelter != null && (!world3.isLoaded(smelter) || AnyFurnace.locked(world3, smelter));
    }

    static int ore(Container furnace2) {
        ItemStack s = furnace2.getItem(0);
        return IronThings.raw(s) ? s.getCount() : 0;
    }

    static int ingot(Container furnace2) {
        ItemStack s = furnace2.getItem(2);
        return IronThings.ingot(s) ? s.getCount() : 0;
    }

    static int burns(ServerLevel world3, Container furnace2) {
        return AnyFurnace.burning(furnace2);
    }

    static int fire(ServerLevel world3, Container furnace2) {
        ItemStack s = furnace2.getItem(1);
        return burns(world3, furnace2) + s.getCount() * AbstractFurnaceBlockEntity.getFuel().getOrDefault(s.getItem(), 0);
    }

    static boolean free(ServerLevel world3, BlockPos p) {
        Container furnace2 = there(world3, p);
        if (furnace2 != null && furnace2.getItem(0).isEmpty() && furnace2.getItem(2).isEmpty() && takesFuel(furnace2)) {
            for (Direction d : Direction.values()) {
                if (world3.getBlockState(p.relative(d)).is(Blocks.HOPPER)) {
                    return false;
                }
            }

            return true;
        } else {
            return false;
        }
    }

    static BlockPos freeNearby(ServerLevel world3, BlockPos where, BlockPos except) {
        BlockPos best = null;
        double nearest = 1024.0;

        for (int kx = SectionPos.blockToSectionCoord(where.getX() - 32); kx <= SectionPos.blockToSectionCoord(where.getX() + 32); kx++) {
            for (int towardZ = SectionPos.blockToSectionCoord(where.getZ() - 32); towardZ <= SectionPos.blockToSectionCoord(where.getZ() + 32); towardZ++) {
                LevelChunk piece3 = world3.getChunkSource().getChunkNow(kx, towardZ);
                if (piece3 != null) {
                    LevelChunkSection[] parts = piece3.getSections();

                    for (int ch = 0; ch < parts.length; ch++) {
                        LevelChunkSection parts2 = parts[ch];
                        int lowerParts = SectionPos.sectionToBlockCoord(piece3.getMinSection() + ch);
                        if (parts2 != null && !parts2.hasOnlyAir() && Math.abs(lowerParts + 8 - where.getY()) <= 24 && parts2.maybeHas(AnyFurnace::block)) {
                            for (int x = 0; x < 16; x++) {
                                for (int y = 0; y < 16; y++) {
                                    for (int z = 0; z < 16; z++) {
                                        if (AnyFurnace.block(parts2.getBlockState(x, y, z))) {
                                            BlockPos p = new BlockPos(
                                                SectionPos.sectionToBlockCoord(kx) + x, lowerParts + y, SectionPos.sectionToBlockCoord(towardZ) + z
                                            );
                                            double d3 = p.distSqr(where);
                                            if (d3 <= nearest && !p.equals(except) && free(world3, p)) {
                                                nearest = d3;
                                                best = p;
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        return best;
    }

    // null - печки нет; сначала спросить waits: там печка есть, но сейчас недоступна.
    static BlockPos choice(BoryaEntity who, ServerLevel world3, BlockPos byHome) {
        IronStock emph = who.stockIron();
        if (emph.smelter2() != null) {
            return !waits(who, world3) && there(world3, emph.smelter2()) != null ? emph.smelter2() : null;
        }

        BlockPos own2 = emph.furnace();
        if (own2 != null && world3.isLoaded(own2)) {
            if (look(world3, own2) == null) {
                emph.furnace(null, false);
            } else if (!IronStock.leftBehind(who, own2) && free(world3, own2)) {
                return own2;
            }
        }

        return freeNearby(world3, byHome, null);
    }

    static boolean inSack(BoryaEntity who) {
        return Box.has(who.bag(), s -> s.is(Items.FURNACE));
    }

    static boolean withDoes(BoryaEntity who, ServerLevel world3) {
        if (!WoodenThings.takeOutStone(who, 8)) {
            return false;
        }

        ItemStack remainder = who.stow(new ItemStack(Items.FURNACE));
        if (!remainder.isEmpty()) {
            who.spawnAtLocation(remainder);
        }

        McFriend.LOGGER.info("Боря: железо — сделал печку из {} булыжника", 8);
        return true;
    }

    static boolean setDown2(BoryaEntity who, ServerLevel world3, BlockPos where) {
        if (WoodenThings.maySetDown(world3, who, where) && !Toss.take(who.bag(), new ItemStack(Items.FURNACE), 1).isEmpty()) {
            if (!world3.getBlockState(where).isAir()) {
                world3.destroyBlock(where, false, who);
            }

            Direction toward = Direction.getNearest(who.getX() - (where.getX() + 0.5), 0.0, who.getZ() - (where.getZ() + 0.5));
            BlockState s = (BlockState)Blocks.FURNACE.defaultBlockState().setValue(AbstractFurnaceBlock.FACING, toward.getAxis().isHorizontal() ? toward : Direction.NORTH);
            // AUDIT-0013: не встала - печка назад в мешок.
            if (!world3.setBlock(where, s, 3)) {
                ItemStack remainder = who.stow(new ItemStack(Items.FURNACE));
                if (!remainder.isEmpty()) {
                    who.spawnAtLocation(remainder);
                }

                return false;
            }

            world3.playSound(null, where, s.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 1.0F, 0.8F);
            world3.gameEvent(GameEvent.BLOCK_PLACE, where, Context.of(who, s));
            who.swing(InteractionHand.MAIN_HAND);
            return true;
        } else {
            return false;
        }
    }

    // Только свою простую печку (Blocks.FURNACE): на месте могла встать модовая (улучшение печи на месте), её не ломает.
    static boolean tookAway(BoryaEntity who, ServerLevel world3, BlockPos where) {
        Container furnace2 = there(world3, where);
        if (furnace2 != null && furnace2.isEmpty() && world3.getBlockState(where).is(Blocks.FURNACE)) {
            who.swing(InteractionHand.MAIN_HAND);
            // AUDIT-0013: печка в мешок, только если блок правда снят.
            if (!world3.destroyBlock(where, false, who)) {
                return false;
            }

            ItemStack remainder = who.stow(new ItemStack(Items.FURNACE));
            if (!remainder.isEmpty()) {
                who.spawnAtLocation(remainder);
            }

            return true;
        } else {
            return false;
        }
    }

    static int placedOre(BoryaEntity who, Container furnace2, int howMany) {
        ItemStack entrance = furnace2.getItem(0);
        if (!entrance.isEmpty() && !IronThings.raw(entrance)) {
            return 0;
        }

        Container sack = who.bag();
        Item kind = entrance.isEmpty() ? ofWhatMore(sack, IronThings::raw) : entrance.getItem();
        if (kind == null || !furnace2.canPlaceItem(ENTRANCE, new ItemStack(kind))) {
            return 0;
        }

        int place3 = room(furnace2, ENTRANCE, kind);
        ItemStack take = Toss.take(sack, new ItemStack(kind), Math.min(howMany, place3));
        if (take.isEmpty()) {
            return 0;
        }

        if (entrance.isEmpty()) {
            furnace2.setItem(0, take);
        } else {
            entrance.grow(take.getCount());
            furnace2.setChanged();
        }

        return take.getCount();
    }

    private static Item ofWhatMore(Container sack, Predicate<ItemStack> what) {
        Map<Item, Integer> tally = new HashMap<>();

        for (int i = 0; i < sack.getContainerSize(); i++) {
            ItemStack s = sack.getItem(i);
            if (!s.isEmpty() && what.test(s)) {
                tally.merge(s.getItem(), s.getCount(), Integer::sum);
            }
        }

        return tally.entrySet().stream().max(Entry.comparingByValue()).map(Entry::getKey).orElse(null);
    }

    static boolean heatIt(BoryaEntity who, ServerLevel world3, Container furnace2, int ore) {
        int must = ore * 200 - fire(world3, furnace2);
        if (must <= 0) {
            return true;
        }

        Container sack = who.bag();
        ItemStack firebox = furnace2.getItem(1);
        Item coal = firebox.isEmpty() ? ofWhatMore(sack, IronThings::coal) : (IronThings.coal(firebox) ? firebox.getItem() : null);
        if (coal != null) {
            must -= report(who, world3, furnace2, coal, (must + 1600 - 1) / 1600) * 1600;
            firebox = furnace2.getItem(1);
        }

        if (must <= 0) {
            return true;
        }

        if (firebox.isEmpty() || plankBurns(firebox)) {
            int plank2 = (must + 300 - 1) / 300;
            sawFuel(who, world3, plank2);
            Item plank = firebox.isEmpty() ? ofWhatMore(sack, Furnace::plankBurns) : firebox.getItem();
            if (plank != null) {
                must -= report(who, world3, furnace2, plank, plank2) * 300;
            }
        }

        return must <= 0;
    }

    private static int report(BoryaEntity who, ServerLevel world3, Container furnace2, Item what, int howMany) {
        ItemStack firebox = furnace2.getItem(1);
        if (!firebox.isEmpty() && !firebox.is(what) || !furnace2.canPlaceItem(FUEL, new ItemStack(what))) {
            return 0;
        }

        int place3 = room(furnace2, FUEL, what);
        ItemStack take = Toss.take(who.bag(), new ItemStack(what), Math.min(howMany, place3));
        if (take.isEmpty()) {
            return 0;
        }

        if (firebox.isEmpty()) {
            furnace2.setItem(1, take);
        } else {
            firebox.grow(take.getCount());
            furnace2.setChanged();
        }

        who.stockIron().placedFuel(world3, what);
        McFriend.LOGGER.info("Боря: железо — положил в печку топливо: {} × {}", take.getCount(), what);
        return take.getCount();
    }

    static boolean existsThanHeatIt(BoryaEntity who) {
        return IronThings.cornerByHim(who) > 0 || woodFuel(who) > 0;
    }

    // Багровые и искажённые доски и стволы - тоже доски и брёвна, но не горят: топливом их не считать.
    static boolean plankBurns(ItemStack s) {
        return WoodenThings.plank(s) && AbstractFurnaceBlockEntity.isFuel(s);
    }

    static boolean logBurns(ItemStack s) {
        return WoodenThings.log(s) && AbstractFurnaceBlockEntity.isFuel(s);
    }

    // Чем он топит сам (heatIt): уголь, доски, брёвна.
    static boolean fuel(ItemStack s) {
        return IronThings.coal(s) || logBurns(s) || plankBurns(s);
    }

    // Дерево на топливо в мешке, в досках.
    static int woodFuel(BoryaEntity who) {
        return Box.count(who.bag(), Furnace::logBurns) * 4 + Box.count(who.bag(), Furnace::plankBurns);
    }

    // Есть ли в мешке, чем топить прямо сейчас: уголь, горючие доски или бревно, которое можно распилить.
    static boolean heatsNow(BoryaEntity who, ServerLevel world3) {
        return IronThings.cornerByHim(who) > 0 || Box.has(who.bag(), Furnace::plankBurns) || sawsFuel(who, world3);
    }

    // Есть ли бревно, которое sawFuel распилит на топливо: доскам из него есть место в мешке.
    static boolean sawsFuel(BoryaEntity who, ServerLevel world3) {
        Container sack = who.bag();

        for (int i = 0; i < sack.getContainerSize(); i++) {
            ItemStack log = sack.getItem(i);
            if (logBurns(log)) {
                ItemStack planks = WoodenThings.plankFrom(world3, log);
                if (plankBurns(planks) && OwnMine.roomForCrafted(sack, planks, i, 1)) {
                    return true;
                }
            }
        }

        return false;
    }

    // Распилить горючие брёвна, пока горючих досок в мешке меньше must.
    private static void sawFuel(BoryaEntity who, ServerLevel world3, int must) {
        Container sack = who.bag();

        for (int i = 0; i < sack.getContainerSize(); i++) {
            while (logBurns(sack.getItem(i)) && Box.count(sack, Furnace::plankBurns) < must) {
                ItemStack log = sack.getItem(i);
                ItemStack planks = WoodenThings.plankFrom(world3, log);
                // Доскам нет места - бревно остаётся целым (как в WoodenThings.inPlank).
                if (!plankBurns(planks) || !OwnMine.roomForCrafted(sack, planks, i, 1)) {
                    break;
                }

                log.shrink(1);
                if (log.isEmpty()) {
                    sack.setItem(i, ItemStack.EMPTY);
                }

                sack.setChanged();
                ItemStack remainder = who.stow(planks);
                if (!remainder.isEmpty()) {
                    // Мешок полон: дальше не пилить, иначе на землю посыпались бы и остальные доски.
                    who.spawnAtLocation(remainder);
                    return;
                }
            }
        }
    }

    static int takeIngot(BoryaEntity who, Container furnace2, int howMany) {
        ItemStack exit = furnace2.getItem(2);
        if (IronThings.ingot(exit) && howMany > 0) {
            int n = Math.min(howMany, exit.getCount());
            ItemStack remainder = who.stow(exit.split(n));
            if (!remainder.isEmpty()) {
                exit.grow(remainder.getCount());
            }

            furnace2.setChanged();
            return n - remainder.getCount();
        } else {
            return 0;
        }
    }

    /** Берёт из печки его железо и отвечает, сколько взято на деле. */
    static int byTakeMy(ServerLevel world3, BlockPos where, int howMany) {
        Container furnace2 = there(world3, where);
        if (furnace2 == null) {
            return 0;
        }

        int remained = howMany;
        ItemStack exit = furnace2.getItem(2);
        if (IronThings.ingot(exit)) {
            int n = Math.min(remained, exit.getCount());
            exit.shrink(n);
            remained -= n;
        }

        ItemStack entrance = furnace2.getItem(0);
        if (remained > 0 && IronThings.raw(entrance)) {
            int n = Math.min(remained, entrance.getCount());
            entrance.shrink(n);
            remained -= n;
        }

        furnace2.setChanged();
        return howMany - remained;
    }

    static ServerPlayer whoFurnace(ServerLevel world3, BlockPos p) {
        Vec3 center = Vec3.atCenterOf(p);
        ServerPlayer withMenu = null;
        ServerPlayer nearest2 = null;
        double nearestMenu = 64.0;
        double nearest = 36.0;

        for (ServerPlayer player : world3.players()) {
            if (!player.isSpectator() && player.isAlive()) {
                double d3 = player.distanceToSqr(center);
                if (AnyFurnace.menu(player.containerMenu) && d3 <= nearestMenu) {
                    nearestMenu = d3;
                    withMenu = player;
                }

                if (d3 <= nearest) {
                    nearest = d3;
                    nearest2 = player;
                }
            }
        }

        return withMenu != null ? withMenu : nearest2;
    }

    /** Отнимает у игрока долг и отдаёт взятое как есть. */
    static List<ItemStack> tookFrom(ServerPlayer player, IronStock.What what, Item thing2, int howMany) {
        List<ItemStack> took = new ArrayList<>();
        int remained = howMany;
        ItemStack inHand = player.containerMenu.getCarried();
        if (remained > 0 && approach2(inHand, what, thing2)) {
            int n = Math.min(remained, inHand.getCount());
            took.add(inHand.split(n));
            remained -= n;
        }

        Container inventory = player.getInventory();

        for (int circle = 0; circle < 2 && remained > 0; circle++) {
            for (int i = 0; i < inventory.getContainerSize() && remained > 0; i++) {
                ItemStack s = inventory.getItem(i);
                boolean fit = circle == 0 ? approach2(s, what, thing2) : what != IronStock.What.FUEL && IronThings.iron(s);
                if (!s.isEmpty() && fit) {
                    int n = Math.min(remained, s.getCount());
                    took.add(s.split(n));
                    remained -= n;
                }
            }
        }

        inventory.setChanged();
        player.containerMenu.broadcastChanges();
        player.inventoryMenu.broadcastChanges();
        return took;
    }

    private static boolean approach2(ItemStack s, IronStock.What what, Item thing2) {
        if (s.isEmpty()) {
            return false;
        }

        return switch (what) {
            case INGOT -> IronThings.ingot(s);
            case ORE -> IronThings.raw(s);
            case FUEL -> s.is(thing2);
        };
    }

    public static void broke2(Level level, Player player, BlockPos where, BlockState what) {
        if (level instanceof ServerLevel world3 && AnyFurnace.block(what)) {
            long now2 = world3.getGameTime();
            BROKE.values().removeIf(with -> now2 - with.whenName() > 200L || now2 < with.whenName());
            BROKE.put(where.immutable(), new Furnace.Broke(player.getUUID(), now2));
        }
    }

    static UUID whoBroke(ServerLevel world3, BlockPos where) {
        Furnace.Broke with = BROKE.remove(where);
        return with != null && world3.getGameTime() - with.whenName() <= 200L && world3.getGameTime() >= with.whenName() ? with.who2() : null;
    }

    private record Broke(UUID who2, long whenName) {
    }
}
