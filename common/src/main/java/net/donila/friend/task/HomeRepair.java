package net.donila.friend.task;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.donila.friend.McFriend;
import net.donila.friend.box.Box;
import net.donila.friend.box.Storage;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.home.BoryaBed;
import net.donila.friend.home.HomeMemory;
import net.donila.friend.skills.BoryaSkills;
import net.donila.friend.wheel.WheelShow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.particles.ParticleTypes;

/** Restores a confirmed blast site: the spots the explosion itself blew up, with their states before the blast. */
public final class HomeRepair implements Task {
    static final int SNAPSHOT_LIMIT = 512;
    static final int BLAST_LIMIT = 1024;
    static final int JOB_LIMIT = 2048;
    static final int MARK_CELLS = 64;
    static final int BORYA_SEARCH = 64;
    static final int BLAST_RADIUS = 8;
    static final int CRATER_DEPTH = 4;
    /** Ground just outside the walls that also goes into the job (a blast hole in front of the doorway). */
    static final int GROUND_MARGIN = 3;
    /** The buttons in his wheel while an offer is open. */
    private static final String REPAIR_YES = "ремонт_да";
    private static final String REPAIR_NO = "ремонт_нет";
    /** How long the player can answer the offer: after a fight a minute was too short to read it and open the wheel. */
    static final long OFFER_DURATION = 20 * 180L;
    /** Without the skill he names it after a blast, at most once in a game day. */
    static final long SKILL_HINT_REPEAT = 24000L;
    static final long RETRY_DELAY = 20 * 30L;
    static final long OFFER_REPEAT = 20 * 120L;
    private static final ResourceLocation REPAIR_OFFER = McFriend.id("repair_offer");
    static final long PENDING_DURATION = 20 * 60 * 10L;
    static final long CHEST_SEARCH_PERIOD = 20L;
    static final long NO_CHEST_DELAY = 20 * 10L;
    static final long CELL_RETRY = 40L;
    static final int CELL_TRIES = 8;
    /** Spots the way-out search goes over before it takes the room for no pocket (H1). */
    static final int WAY_OUT_SPOTS = 32;
    /** Walks that never got him to a cell before it is left as it is. */
    static final int WALK_TRIES = 3;
    /** How long one walk to a cell may take before it counts as failed. */
    static final long CELL_WALK_LIMIT = 20 * 10L;
    /** Watchdog: the job ends when nothing went in for this long of work since the last placed block (or the start). */
    static final long WORK_EXTEND = 20 * 180L;
    static final long DROP_SCAN_PERIOD = 20L;
    /** Lower cells first, so a block resting on another one is placed after its support. */
    private static final Comparator<Cell> BOTTOM_UP = Comparator.comparingInt(cell -> cell.pos.getY());
    private final TowardTheChest walk = new TowardTheChest(16.0);
    private final Map<Item, Long> noChestUntil = new HashMap<>();
    /** What the chest walk was for, and what a chest held that he couldn't get to (the end line names it, G2). */
    private final Set<Item> chestWanted = new HashSet<>();
    private final Set<Item> unreached = new HashSet<>();
    /** Only for the acceptance commands: the live game takes the damage from the explosion itself, not a snapshot. */
    private final Map<Long, CompoundTag> snapshot = new LinkedHashMap<>();
    private final List<Cell> crater = new ArrayList<>();
    private final List<Cell> structure = new ArrayList<>();
    private UUID requester;
    private boolean offered;
    private boolean accepted;
    private boolean paused;
    private boolean ci;
    private long reviewUntil;
    private long pendingUntil;
    private long nextOffer;
    private long nextSkillHint;
    private long nextPlacement;
    private long nextChestSearch;
    /** The "waiting for material, no chest to take it from" log line went out for this job. */
    private boolean toldNoChest;
    private long nextDropScan;
    private Cell walkCell;
    private long walkSince;
    private int minX, minY, minZ, maxX, maxY, maxZ;
    private int spent;
    private BlockPos chestTarget;
    private ItemEntity dropTarget;
    private int markFrom;

    public void offer(BoryaEntity who) {
        if (!(who.level() instanceof ServerLevel world)) return;
        long now = world.getGameTime();
        HomeMemory.Home home = who.home().home();
        if (accepted && !paused) return;
        boolean skill = ci || BoryaSkills.learned(BoryaSkills.BUILD_UNLOCK);
        // A world from before the skill was needed: only the open offer goes, an accepted or paused job is finished.
        if (offered && !paused && !skill) withdrawOffer(now, 0L);
        if (offered || paused) {
            ServerPlayer player = requester(world);
            if (paused && !eligible(who, player) && HouseholdChests.playerNearby(who, 12) instanceof ServerPlayer other
                && eligible(who, other)) player = other;
            if (offered && reviewUntil <= 0L) reviewUntil = now + OFFER_DURATION;
            if (!ci && !paused) {
                if (!atDamage(who, player) || !mayRepair(who) || home == null) {
                    // The player walked off the damage (or Borya got busy) before anyone could answer: nobody
                    // declined, so he asks again soon after both are back, not after the full OFFER_REPEAT. Where
                    // Borya's own idling took him doesn't count: NothingToDo doesn't wander off while an offer is open.
                    McFriend.LOGGER.info("Боря: ремонт — отошёл от дома или игрока, предложу снова, блоков {}", remaining());
                    withdrawOffer(now, RETRY_DELAY);
                    return;
                }
                if (now >= reviewUntil) {
                    McFriend.LOGGER.info("Боря: ремонт — на предложение не ответили, спрошу через 2 минуты");
                    withdrawOffer(now, OFFER_REPEAT);
                    return;
                }
            }
            if (!ci && paused && !eligible(who, player)) return;
            if (now % 10 == 0) mark(world, player);
            return;
        }
        if (home == null || now % 10 != 0 || remaining() == 0) return;
        // The offer waits until Borya is back at the house (his own jobs may have taken him off right after the
        // blast) and a player is next to him. Only that time counts towards forgetting the damage: asleep at a
        // bed outside or with the player far off, it used to be forgotten before anyone could answer.
        Player nearby = HouseholdChests.playerNearby(who, 12);
        boolean together = nearHome(home, who.position()) && nearby instanceof ServerPlayer near && eligible(who, near);
        if (!together && skill) pendingUntil += 10;
        if (now < nextOffer) return;
        if (!ci && now >= pendingUntil) {
            McFriend.LOGGER.info("Боря: ремонт — никто не пришёл, забыл повреждение, блоков {}", remaining());
            discard(now);
            return;
        }
        if (!together) return;
        ServerPlayer player = (ServerPlayer) nearby;
        if (!skill) {
            // The damage stays remembered for PENDING_DURATION: the skill bought meanwhile still helps.
            if (now >= nextSkillHint) {
                nextSkillHint = now + SKILL_HINT_REPEAT;
                McFriend.LOGGER.info("Боря: ремонт — нет навыка «Строительство», не предлагаю, блоков {}", remaining());
                player.displayClientMessage(
                    Component.translatable("mcfriend.repair.skill", Component.keybind("key.mcfriend.skills")), false);
            }
            return;
        }
        // The phrase keeps the default pause of Said.term (30 min), much longer than OFFER_REPEAT: on that pause the
        // offer goes on without it, the chat line and the marks carry it. Silent for another reason (angry, no
        // line) - he asks later, as before.
        if (!who.answer2(REPAIR_OFFER, player) && who.said().may(REPAIR_OFFER, now)) return;
        beginOffer(player.getUUID(), now);
        McFriend.LOGGER.info("Боря: ремонт — предлагаю {}, блоков {}", player.getGameProfile().getName(), remaining());
        player.displayClientMessage(Component.translatable(
            "mcfriend.repair.offer", remaining(), Component.keybind("key.mcfriend.wheel")), false);
    }

    /** Only while an offer is open, and only for a player whose right-click would answer it. */
    public void wheel(BoryaEntity who, Player player, List<WheelShow.Answer> answers) {
        if (!offered || paused || !nearby(who, player)) return;
        answers.add(new WheelShow.Answer(REPAIR_YES, "Починить", true, ""));
        answers.add(new WheelShow.Answer(REPAIR_NO, "Не надо", true, ""));
    }

    public static boolean isChoice(String id) {
        return REPAIR_YES.equals(id) || REPAIR_NO.equals(id);
    }

    public boolean choice(BoryaEntity who, Player player, String id) {
        McFriend.LOGGER.info("Боря: колесо — ремонт: «{}»", REPAIR_NO.equals(id) ? "Не надо" : "Починить");
        return answer(who, player, REPAIR_NO.equals(id));
    }

    /** Right-click with an empty hand; sneaking means no. */
    public boolean interact(BoryaEntity who, Player player) {
        return answer(who, player, player.isShiftKeyDown());
    }

    /** Borya is shared: any player next to him answers the offer, stops, resumes or cancels the job. */
    private boolean answer(BoryaEntity who, Player player, boolean no) {
        if ((!offered && !paused && !accepted) || !nearby(who, player)) return false;
        ServerLevel world = (ServerLevel) who.level();
        long now = world.getGameTime();
        if (no) {
            if (accepted) {
                paused = true;
                accepted = false;
                player.displayClientMessage(Component.translatable("mcfriend.repair.stopped", remaining()), true);
            } else if (paused) {
                discard(now);
                player.displayClientMessage(Component.translatable("mcfriend.repair.cancelled"), true);
            } else {
                discard(now);
                player.displayClientMessage(Component.translatable("mcfriend.repair.declined"), true);
            }
            return true;
        }
        if (paused) {
            if (!eligible(who, player)) return true;
            requester = player.getUUID();
            paused = false;
            accepted = true;
            reviewUntil = now + 20 * 180L;
            player.displayClientMessage(Component.translatable("mcfriend.repair.resumed", remaining()), true);
            return true;
        }
        if (accepted) return true;
        if (now >= reviewUntil || !eligible(who, player) || remaining() == 0) {
            // Borya busy or the offer late: the damage stays pending for the next offer; the player wanted it, so
            // that one comes soon.
            if (remaining() == 0) discard(now);
            else withdrawOffer(now, RETRY_DELAY);
            player.displayClientMessage(Component.translatable("mcfriend.repair.changed"), true);
        } else {
            requester = player.getUUID();
            accepted = true;
            offered = false;
            reviewUntil = now + 20 * 180L;
            spent = 0;
        }
        return true;
    }

    public void save(CompoundTag tag) {
        if (remaining() == 0) return;
        CompoundTag repair = new CompoundTag();
        repair.putBoolean("Offered", offered);
        repair.putBoolean("Accepted", accepted);
        repair.putBoolean("Paused", paused);
        repair.putBoolean("Ci", ci);
        repair.putLong("ReviewUntil", reviewUntil);
        repair.putLong("PendingUntil", pendingUntil);
        repair.putInt("Spent", spent);
        repair.putIntArray("Bounds", new int[]{minX, minY, minZ, maxX, maxY, maxZ});
        if (requester != null) repair.putUUID("Who", requester);
        repair.put("Crater", writeCells(crater));
        repair.put("Structure", writeCells(structure));
        tag.put("HomeRepair", repair);
    }

    public void load(CompoundTag tag) {
        snapshot.clear();
        crater.clear();
        structure.clear();
        offered = accepted = paused = ci = false;
        requester = null;
        spent = 0;
        if (!tag.contains("HomeRepair")) return;
        CompoundTag repair = tag.getCompound("HomeRepair");
        offered = repair.getBoolean("Offered");
        accepted = repair.getBoolean("Accepted");
        paused = repair.getBoolean("Paused");
        ci = repair.getBoolean("Ci");
        reviewUntil = repair.getLong("ReviewUntil");
        pendingUntil = repair.getLong("PendingUntil");
        spent = repair.getInt("Spent");
        int[] bounds = repair.getIntArray("Bounds");
        if (bounds.length == 6) {
            minX = bounds[0]; minY = bounds[1]; minZ = bounds[2];
            maxX = bounds[3]; maxY = bounds[4]; maxZ = bounds[5];
        }
        if (repair.hasUUID("Who")) requester = repair.getUUID("Who");
        // Saves of the snapshot version may still carry "Snapshot" and "Frozen": the damage is now taken from the blast.
        // AUDIT-0008: at most JOB_LIMIT cells and each spot once, like a recorded blast; a plan with nothing left to
        // place is no plan, so a broken save can't keep him "accepted" forever and block the next repair.
        Set<BlockPos> seen = new HashSet<>();
        readCells(repair.getList("Crater", 10), crater, seen);
        readCells(repair.getList("Structure", 10), structure, seen);
        if (remaining() == 0) {
            crater.clear();
            structure.clear();
            offered = accepted = paused = false;
            return;
        }
        if (accepted && reviewUntil <= 0L) {
            accepted = false;
            paused = remaining() > 0;
        } else if (accepted) {
            paused = false;
        }
    }

    public boolean captureCi(BoryaEntity who) {
        if (!(who.level() instanceof ServerLevel world)) return false;
        HomeMemory.Home home = who.home().home();
        if (home == null) return false;
        ci = true;
        capture(world, home);
        return !snapshot.isEmpty();
    }

    public boolean prepareCi(BoryaEntity who, ServerPlayer player) {
        if (!(who.level() instanceof ServerLevel world)) return false;
        HomeMemory.Home home = who.home().home();
        if (home == null) return false;
        ci = true;
        if (snapshot.isEmpty()) capture(world, home);
        if (!detect(world, home, player)) return false;
        beginOffer(player == null ? who.getUUID() : player.getUUID(), world.getGameTime());
        return true;
    }

    public boolean acceptCi(BoryaEntity who) {
        if (remaining() == 0) return false;
        ci = true;
        accepted = true;
        offered = false;
        paused = false;
        reviewUntil = who.level().getGameTime() + 20 * 180L;
        spent = 0;
        return true;
    }

    public void pauseCi() {
        if (accepted || offered) {
            paused = true;
            accepted = false;
        }
    }

    public boolean resumeCi(BoryaEntity who) {
        if (!paused || remaining() == 0) return false;
        paused = false;
        accepted = true;
        reviewUntil = who.level().getGameTime() + 20 * 180L;
        return true;
    }

    public String status() {
        return "remaining=" + remaining()
            + " crater=" + open(crater)
            + " structure=" + open(structure)
            + " spent=" + spent
            + " accepted=" + accepted
            + " paused=" + paused
            + " offered=" + offered
            + " pendingUntil=" + pendingUntil
            + " bounds=" + minX + "," + minY + "," + minZ + ":" + maxX + "," + maxY + "," + maxZ;
    }

    /** A repair offer waits for an answer: idle wandering stays put meanwhile. */
    public boolean offerOpen() {
        return offered;
    }

    public int remaining() {
        return open(crater) + open(structure);
    }

    public int spent() {
        return spent;
    }

    public int[] bounds() {
        return new int[]{minX, minY, minZ, maxX, maxY, maxZ};
    }

    @Override public String name() { return "чинит дом"; }
    @Override public int rank() { return 14; }
    @Override public UUID doneFor(BoryaEntity who) { return requester; }
    @Override public boolean claims(BoryaEntity who) { return accepted && !paused && remaining() > 0 && !hungry(who); }

    @Override
    public void begin(BoryaEntity who) {
        long now = who.level().getGameTime();
        walk.anew(now);
        // Time away from the job (eating, a fight) is not time without a placed block.
        reviewUntil = now + WORK_EXTEND;
        nextPlacement = now;
        nextChestSearch = now;
        noChestUntil.clear();
        unreached.clear();
        chestTarget = null;
        dropTarget = null;
        nextDropScan = now;
    }

    @Override
    public void tick(BoryaEntity who) {
        ServerLevel world = (ServerLevel) who.level();
        long now = world.getGameTime();
        HomeMemory.Home home = who.home().home();
        Player player = ci ? null : requester(world);
        if (accepted && reviewUntil <= 0L) reviewUntil = now + 20 * 180L;
        if (!ci && now >= reviewUntil) {
            // Watchdog: nothing went in for 3 minutes (no way to the rest, no material, stuck): the rest is left.
            finish(who, player);
            return;
        }
        // Whether the player left is measured from the damage, not from Borya: after a meal or a hunt far off he
        // walks back by himself, and the player who stayed at the house is not told that he went away (F4).
        boolean playerLeft = !ci && !atDamage(who, player);
        if (home == null || (!ci && (playerLeft || !mayRepair(who))) || now >= reviewUntil) {
            if (!ci) {
                // Paused (the player walked off, Borya got busy): say so, or the player waits for nothing.
                if (accepted) McFriend.LOGGER.info("Боря: ремонт — пауза ({}), блоков {}",
                    playerLeft ? "игрок ушёл от повреждения" : "Боря занят", remaining());
                if (accepted && player != null) player.displayClientMessage(Component.translatable(
                    playerLeft ? "mcfriend.repair.paused_away" : "mcfriend.repair.paused", remaining()), true);
                accepted = false;
                paused = remaining() > 0;
            }
            return;
        }
        prune(world);
        if (remaining() == 0) {
            finish(who, player);
            return;
        }
        if (chestTarget != null) {
            fetch(who, world, now);
            return;
        }
        if (collectDrop(who, world, now)) return;
        // Bottom up across both lists, so a crater is filled before the floor over it (the floor went first and
        // sealed the crater cells under it).
        Cell wall = pick(world, structure, now);
        Cell ground = pick(world, crater, now);
        boolean craterPass = ground != null && (wall == null || ground.pos.getY() <= wall.pos.getY());
        Cell next = craterPass ? ground : wall;
        if (next == null) {
            if (!waiting(structure, now) && !waiting(crater, now)) needsChest(who, world);
            return;
        }
        Item material = itemOf(blockOf(next.state));
        if (material != null && HouseholdChests.howManyInSack(who, stack -> stack.is(material)) <= 0) {
            // Nothing to put there: the chests first, else the next cell - without walking up to this one (he
            // used to walk along the walls from hole to hole while waiting for planks, and the crater cells,
            // which had dirt, never got their turn).
            if (!needsChest(who, world)) next.skip = true;
            // No cell left he can try: he ends now with the end line, not after the watchdog's 3 silent minutes
            // (the acceptance commands have no watchdog either and wait for material).
            if (!ci && chestTarget == null && nothingToTry(who, world, now)) finish(who, player);
            return;
        }
        if (next != walkCell) {
            walkCell = next;
            walkSince = now;
        }
        // The way back to the house (after a meal or a hunt far off) is not a failed walk to this cell.
        if (!nearHome(home, who.position())) walkSince = now;
        if (!withinReach(who, next.pos) && !walk.alongWillReach(who, next.pos, 1.8)) {
            // The walk's own limit is a minute: a route that ends short of the cell just stands there that long.
            if (walk.notLeftPlace(now) || now - walkSince > CELL_WALK_LIMIT) {
                // No way to this cell from here: the other cells first, with a fresh walk (the stuck count of
                // this one would skip every next cell too). A cell he never gets to is left as it is, so the
                // job ends instead of walking around a sealed spot (dirt under a floor) until the time runs out;
                // a crater cell with a block over it (under the floor) is left at the first failed walk.
                walk.anew(now);
                walkCell = null;
                if (++next.walkFailures >= WALK_TRIES || (craterPass && covered(world, next.pos))) {
                    next.done = true;
                    McFriend.LOGGER.info("Боря: ремонт — до {} не дойти, оставляю", next.pos.toShortString());
                } else {
                    next.skip = true;
                }
            }
            return;
        }
        walk.stop(who);
        if (now < nextPlacement) return;
        if (!world.getEntities(who, new AABB(next.pos), entity -> entity instanceof LivingEntity).isEmpty()) {
            next.waitUntil = now + CELL_RETRY;
            return;
        }
        place(who, world, player, next, craterPass);
    }

    @Override
    public boolean done(BoryaEntity who) {
        if (!accepted || paused) return true;
        if (!hungry(who)) return false;
        McFriend.LOGGER.info("Боря: ремонт — проголодался, сначала поем, блоков {}", remaining());
        return true;
    }

    /**
     * Hunger wins: «Поесть» ranks below the repair, so it never took over and he starved at the job. While his
     * eating would start (or goes on), the job steps aside and stays accepted; it goes on once he has eaten.
     */
    private static boolean hungry(BoryaEntity who) {
        Eat eat = who.tasks().find(Eat.class);
        return who.tasks().current() instanceof Eat || (eat != null && eat.claims(who));
    }

    @Override
    public void end(BoryaEntity who) {
        walk.stop(who);
        chestTarget = null;
        dropTarget = null;
    }

    private void capture(ServerLevel world, HomeMemory.Home home) {
        snapshot.clear();
        int[] box = homeBox(home);
        for (BlockPos pos : BlockPos.betweenClosed(box[0], box[1], box[2], box[3], box[4], box[5])) {
            if (snapshot.size() >= SNAPSHOT_LIMIT) break;
            if (!world.isLoaded(pos) || !inRepairZone(home, pos)) continue;
            BlockState state = world.getBlockState(pos);
            if (!allowed(world, pos, state) || notGround(world, home, pos, state)) continue;
            snapshot.put(pos.asLong(), NbtUtils.writeBlockState(state));
        }
    }

    private boolean detect(ServerLevel world, HomeMemory.Home home, Player player) {
        crater.clear();
        structure.clear();
        resetBounds();
        for (Map.Entry<Long, CompoundTag> entry : snapshot.entrySet()) {
            BlockPos pos = BlockPos.of(entry.getKey());
            if (!insideZone(world, home, pos, player)) continue;
            if (!world.getBlockState(pos).isAir()) continue;
            BlockState saved = readState(world, entry.getValue());
            Block block = saved.getBlock();
            if (block == null || block == Blocks.AIR || itemOf(block) == null || secondPart(saved)) continue;
            Cell cell = new Cell(pos.immutable(), entry.getValue());
            if (craterCell(block, pos, home)) crater.add(cell);
            else structure.add(cell);
            include(pos);
        }
        crater.sort(BOTTOM_UP);
        structure.sort(BOTTOM_UP);
        return remaining() > 0;
    }

    private void prune(ServerLevel world) {
        pruneList(world, crater);
        pruneList(world, structure);
    }

    /** A cell that is no longer air (a player's block, water, snow, fire) is left as it is. */
    private void pruneList(ServerLevel world, List<Cell> cells) {
        for (Cell cell : cells) {
            if (cell.done || !world.isLoaded(cell.pos)) continue;
            if (!world.getBlockState(cell.pos).isAir()) cell.done = true;
            else if (!inBounds(cell.pos)) giveUp(cell, "вне границ ремонта");
        }
    }

    private Cell pick(ServerLevel world, List<Cell> cells, long now) {
        for (Cell cell : cells) {
            if (cell.done || cell.skip || cell.waitUntil > now || !world.isLoaded(cell.pos)) continue;
            if (!world.getBlockState(cell.pos).isAir()) {
                cell.done = true;
                continue;
            }
            return cell;
        }
        for (Cell cell : cells) cell.skip = false;
        return null;
    }

    private static boolean waiting(List<Cell> cells, long now) {
        for (Cell cell : cells) if (!cell.done && cell.waitUntil > now) return true;
        return false;
    }

    /** Someone stands in the cell or its block can't stand yet: try other cells first, give up after a few tries. */
    private static void retryLater(Cell cell, long now, String why) {
        cell.waitUntil = now + CELL_RETRY;
        if (++cell.failures >= CELL_TRIES) giveUp(cell, why);
    }

    /** A cell he gives up stays a hole: one line says where and why, so no hole is left silently (G3). */
    private static void giveUp(Cell cell, String why) {
        cell.done = true;
        McFriend.LOGGER.info("Боря: ремонт — {} оставляю: {}", cell.pos.toShortString(), why);
    }

    private void place(BoryaEntity who, ServerLevel world, Player player, Cell cell, boolean craterPass) {
        HomeMemory.Home home = who.home().home();
        if (home == null || !insideZone(world, home, cell.pos, player) || !inBounds(cell.pos)) {
            giveUp(cell, "вне зоны ремонта или туда нельзя ставить");
            return;
        }
        if (!world.getBlockState(cell.pos).isAir()) {
            cell.done = true;
            return;
        }
        // A job from an older save still remembers ripe plants.
        BlockState state = justPlanted(readState(world, cell.state));
        Block block = state.getBlock();
        if (block == null || block == Blocks.AIR) {
            giveUp(cell, "неизвестный блок");
            return;
        }
        Item item = itemOf(block);
        if (item == null || secondPart(state)) {
            giveUp(cell, "у блока нет предмета");
            return;
        }
        int have = HouseholdChests.howManyInSack(who, stack -> stack.is(item));
        if (have <= 0) {
            if (!needsChest(who, world)) cell.skip = true;
            return;
        }
        long now = world.getGameTime();
        // A double slab or four candles take as many items as they hold; with fewer items he puts back fewer.
        state = withUnits(state, Math.min(have, units(state)));
        int cost = units(state);
        BlockPos otherPos = otherPart(cell.pos, state);
        if (otherPos != null && (!world.getBlockState(otherPos).isAir()
            || !world.getEntities(who, new AABB(otherPos), entity -> entity instanceof LivingEntity).isEmpty())) {
            retryLater(cell, now, "место второй половины занято");
            return;
        }
        // The entity checks above leave Borya himself out: he must not wall himself in (he used to place a
        // block into the cell he stood in and choke in it).
        if (who.getBoundingBox().intersects(new AABB(cell.pos))
            || (otherPos != null && who.getBoundingBox().intersects(new AABB(otherPos)))) {
            if (craterPass && otherPos == null && cell.pos.getY() == who.getBlockY()) {
                // The crater cell at his feet (the crater floor he walks on): jump and put the block under himself,
                // as when he builds a pillar; in the air above the cell the check above lets it through. Only in
                // the crater: in a wall gap this climbed him up the wall onto its top, where he got stuck.
                if (who.onGround()) {
                    who.getJumpControl().jump();
                    if (++cell.failures >= CELL_TRIES) giveUp(cell, "не вышло поставить под себя");
                }
                return;
            }
            // He stands in the cell (feet or head): first a step to a free spot next to him, and only when he is
            // still in it next time does the try count. In a wall gap every try went this way, and 8 tries later
            // the cell was dropped with planks in the bag (G3).
            if (!cell.steppedAside && stepAside(who, world, cell.pos, otherPos)) {
                cell.steppedAside = true;
                cell.waitUntil = now + CELL_RETRY;
                return;
            }
            retryLater(cell, now, "сам стоит в клетке");
            stepAside(who, world, cell.pos, otherPos);
            return;
        }
        // Nor may he shut himself in from the side (G4): in a pit under the floor he put the floor planks around his
        // head, no spot next to him was left free and he stood sealed in it. A block that would take his last way
        // out waits for later (he places it from elsewhere), after a few tries it is given up with a line. Under the
        // floor the cell right above his head never goes in from there: it is the one he needs free to step up (H1).
        List<BlockPos> filled = otherPos == null ? List.of(cell.pos) : List.of(cell.pos, otherPos);
        BlockPos feet = who.blockPosition();
        boolean overHeadUnderFloor = feet.getY() <= home.lower() && filled.contains(feet.above(2));
        if (overHeadUnderFloor || (wayOut(world, home, feet, List.of()) && !wayOut(world, home, feet, filled))) {
            retryLater(cell, now, "закрыл бы себе выход");
            return;
        }
        if (Colonies.closed(world, cell.pos)) {
            retryLater(cell, now, "земля колонии закрыта");
            return;
        }
        if (!state.canSurvive(world, cell.pos) || !world.setBlock(cell.pos, state, Block.UPDATE_ALL)) {
            retryLater(cell, now, "блок тут не держится");
            return;
        }
        // A door or a bed is one item: both halves go in together.
        if (otherPos != null) world.setBlock(otherPos, otherState(state), Block.UPDATE_ALL);
        spend(who, item, cost);
        who.swing(InteractionHand.MAIN_HAND);
        cell.done = true;
        spent++;
        // The 3 minutes count again from each placed block: while blocks go in, the job keeps going.
        reviewUntil = now + WORK_EXTEND;
        nextPlacement = world.getGameTime() + 12;
        walk.anew(world.getGameTime());
        McFriend.LOGGER.info("Боря: ремонт — поставил {} в {} ({})", id(state), cell.pos.toShortString(), craterPass ? "воронка" : "стена");
        if (remaining() == 0) finish(who, player);
    }

    /**
     * Close enough to put the block in without walking: next to the cell, from two below up to three above his
     * feet, so the top row of a wall is reached from the floor (the walk alone stops at 2.5 up or down).
     */
    private static boolean withinReach(BoryaEntity who, BlockPos cell) {
        double dx = who.getX() - (cell.getX() + 0.5);
        double dz = who.getZ() - (cell.getZ() + 0.5);
        double up = cell.getY() - who.getY();
        return Math.hypot(dx, dz) <= 1.8 && up > -2.5 && up < 3.5;
    }

    /** Something solid somewhere above the cell, up to the top of the repair area: no way in from above. */
    private boolean covered(ServerLevel world, BlockPos cell) {
        for (int y = cell.getY() + 1; y <= maxY + 1; y++) {
            BlockPos above = new BlockPos(cell.getX(), y, cell.getZ());
            if (!world.getBlockState(above).getCollisionShape(world, above).isEmpty()) return true;
        }
        return false;
    }

    /**
     * He stands where the block goes: one step to a free spot next to him that is no other open cell (in a wall gap
     * the next cell of the gap is free too), the block waits for him to get out. False: no such spot.
     */
    private boolean stepAside(BoryaEntity who, ServerLevel world, BlockPos cell, BlockPos otherPos) {
        BlockPos feet = who.blockPosition();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos spot = feet.relative(side);
            if (spot.equals(cell) || spot.equals(otherPos) || spot.above().equals(cell)) continue;
            if (openCell(spot) || openCell(spot.above())) continue;
            if (!world.getBlockState(spot).getCollisionShape(world, spot).isEmpty()) continue;
            if (!world.getBlockState(spot.above()).getCollisionShape(world, spot.above()).isEmpty()) continue;
            if (!world.getBlockState(spot.below()).isFaceSturdy(world, spot.below(), Direction.UP)) continue;
            if (who.sendTo(spot)) return true;
        }
        return false;
    }

    /**
     * A way out of where he stands, with the {@code filled} cells taken as solid: from his feet over the spots he can
     * stand on (free two high, solid underfoot; level, one down, or one up when the cell above his head is free too)
     * to a spot open to the sky or outside the repair zone. Only a free spot next to him was not enough (H1): under
     * the floor it was the dead end of the same pocket. More than WAY_OUT_SPOTS spots without either: no pocket.
     */
    private static boolean wayOut(ServerLevel world, HomeMemory.Home home, BlockPos feet, List<BlockPos> filled) {
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> ahead = new ArrayDeque<>();
        seen.add(feet);
        ahead.add(feet);
        while (!ahead.isEmpty()) {
            BlockPos spot = ahead.poll();
            if (!inRepairZone(home, spot) || openToSky(world, spot, filled)) return true;
            if (seen.size() >= WAY_OUT_SPOTS) return true;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos next = spot.relative(side);
                BlockPos reached = null;
                if (free(world, next, filled) && free(world, next.above(), filled)) {
                    if (!free(world, next.below(), filled)) reached = next;
                    else if (!free(world, next.below(2), filled)) reached = next.below();
                } else if (free(world, next.above(), filled) && free(world, next.above(2), filled)
                    && free(world, spot.above(2), filled)) {
                    reached = next.above();
                }
                if (reached != null && seen.add(reached)) ahead.add(reached);
            }
        }
        return false;
    }

    /** Nothing that blocks movement above the spot (the heightmap), and none of the {@code filled} cells either. */
    private static boolean openToSky(ServerLevel world, BlockPos spot, List<BlockPos> filled) {
        if (spot.getY() < world.getHeight(Heightmap.Types.MOTION_BLOCKING, spot.getX(), spot.getZ())) return false;
        for (BlockPos pos : filled) {
            if (pos.getX() == spot.getX() && pos.getZ() == spot.getZ() && pos.getY() > spot.getY()) return false;
        }
        return true;
    }

    private static boolean free(ServerLevel world, BlockPos pos, List<BlockPos> filled) {
        return !filled.contains(pos) && world.getBlockState(pos).getCollisionShape(world, pos).isEmpty();
    }

    private boolean openCell(BlockPos pos) {
        for (Cell cell : structure) if (!cell.done && cell.pos.equals(pos)) return true;
        for (Cell cell : crater) if (!cell.done && cell.pos.equals(pos)) return true;
        return false;
    }

    /** Looks for missing materials in the home's chests at most once a second; an item no chest had waits longer. */
    private boolean needsChest(BoryaEntity who, ServerLevel world) {
        long now = world.getGameTime();
        if (now < nextChestSearch) return false;
        nextChestSearch = now + CHEST_SEARCH_PERIOD;
        Set<Item> wanted = new HashSet<>();
        collectMissing(who, structure, now, wanted);
        collectMissing(who, crater, now, wanted);
        if (wanted.isEmpty()) return false;
        List<BlockPos> chests = homeChests(who, world);
        for (BlockPos pos : chests) {
            Container box = Box.at(world, pos);
            if (box != null && Box.has(box, stack -> wanted.contains(stack.getItem()))) {
                chestTarget = pos;
                chestWanted.clear();
                chestWanted.addAll(wanted);
                walk.anew(now);
                return true;
            }
        }
        for (Item item : wanted) noChestUntil.put(item, now + NO_CHEST_DELAY);
        // S-A: without a usable chest (a hopper in its place) he waited silently; one log line per job says why.
        if (!toldNoChest) {
            toldNoChest = true;
            McFriend.LOGGER.info("Боря: ремонт — жду материал {}: в доме нет сундука, из которого можно взять (годных сундуков {})",
                wanted.stream().map(BuiltInRegistries.ITEM::getKey).toList(), chests.size());
        }
        return false;
    }

    /**
     * Every open cell lacks its material: none in the bag, the home's chests were searched for it without luck, and no
     * such drop lies in the damaged area (cells waiting for someone to step out still count as tryable). F2: after a
     * meal, the door missing, he stood 3 min without a placement or a line until the watchdog ended the job.
     */
    private boolean nothingToTry(BoryaEntity who, ServerLevel world, long now) {
        Set<Item> lacking = new HashSet<>();
        for (List<Cell> cells : List.of(structure, crater)) {
            for (Cell cell : cells) {
                if (cell.done) continue;
                Item item = itemOf(blockOf(cell.state));
                if (item == null || cell.waitUntil > now) return false;
                if (lacking.contains(item)) continue;
                if (noChestUntil.getOrDefault(item, 0L) <= now || HouseholdChests.howManyInSack(who, stack -> stack.is(item)) > 0) {
                    return false;
                }
                lacking.add(item);
            }
        }
        AABB area = new AABB(minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1).inflate(1.0);
        return world.getEntitiesOfClass(ItemEntity.class, area, this::wantedDrop).isEmpty();
    }

    private void collectMissing(BoryaEntity who, List<Cell> cells, long now, Set<Item> wanted) {
        for (Cell cell : cells) {
            if (cell.done) continue;
            Item item = itemOf(blockOf(cell.state));
            if (item == null || wanted.contains(item) || noChestUntil.getOrDefault(item, 0L) > now) continue;
            if (HouseholdChests.howManyInSack(who, stack -> stack.is(item)) > 0) continue;
            wanted.add(item);
        }
    }

    /** Chests and barrels of the home, from the loaded chunks' block entities instead of a block-by-block scan. */
    private static List<BlockPos> homeChests(BoryaEntity who, ServerLevel world) {
        List<BlockPos> chests = new ArrayList<>();
        HomeMemory.Home home = who.home().home();
        if (home == null) return chests;
        int[] box = homeBox(home);
        for (int chunkX = SectionPos.blockToSectionCoord(box[0]); chunkX <= SectionPos.blockToSectionCoord(box[3]); chunkX++) {
            for (int chunkZ = SectionPos.blockToSectionCoord(box[2]); chunkZ <= SectionPos.blockToSectionCoord(box[5]); chunkZ++) {
                LevelChunk chunk = world.getChunkSource().getChunkNow(chunkX, chunkZ);
                if (chunk == null) continue;
                for (BlockEntity entity : chunk.getBlockEntities().values()) {
                    BlockPos pos = entity.getBlockPos();
                    if ((entity instanceof ChestBlockEntity || entity instanceof BarrelBlockEntity)
                        && BoryaBed.inHome(home, pos) && !Box.trapped(world, pos) && Storage.is(world, pos)) {
                        chests.add(pos.immutable());
                    }
                }
            }
        }
        chests.sort(Comparator.comparingDouble(pos -> pos.distToCenterSqr(who.position())));
        return chests;
    }

    /** How many open cells need each item. */
    private static void countOpen(List<Cell> cells, Map<Item, Integer> counts) {
        for (Cell cell : cells) {
            if (cell.done) continue;
            Item item = itemOf(blockOf(cell.state));
            if (item != null) counts.merge(item, 1, Integer::sum);
        }
    }

    /** The same test as {@link #homeChests}, for one spot right before he takes from it. */
    private static boolean homeChest(BoryaEntity who, ServerLevel world, BlockPos pos) {
        HomeMemory.Home home = who.home().home();
        BlockEntity entity = world.getBlockEntity(pos);
        return home != null && (entity instanceof ChestBlockEntity || entity instanceof BarrelBlockEntity)
            && BoryaBed.inHome(home, pos) && !Box.trapped(world, pos) && Storage.is(world, pos);
    }

    private void fetch(BoryaEntity who, ServerLevel world, long now) {
        if (!walk.alongWillReach(who, chestTarget, 1.8)) {
            if (walk.notLeftPlace(now)) {
                // The usual walk tries didn't get him there (from the bottom of the crater): for what he went for it
                // counts as "no chest", so the job ends at once when nothing else can be tried, not after the
                // watchdog's 3 minutes of setting off for the same chest every second (G2).
                Container box = Box.at(world, chestTarget);
                for (Item item : chestWanted) {
                    noChestUntil.put(item, now + NO_CHEST_DELAY);
                    if (box != null && Box.has(box, stack -> stack.is(item))) unreached.add(item);
                }
                McFriend.LOGGER.info("Боря: ремонт — до сундука {} не дойти, без него: {}", chestTarget.toShortString(),
                    chestWanted.stream().map(BuiltInRegistries.ITEM::getKey).toList());
                chestTarget = null;
                walk.anew(now);
            }
            return;
        }
        walk.stop(who);
        // AUDIT-0025: only from a home chest or barrel still standing there (not whatever container took its place),
        // and per item only what the open cells still lack after the bag.
        Container box = homeChest(who, world, chestTarget) ? Box.at(world, chestTarget) : null;
        if (box != null) {
            Map<Item, Integer> lacking = new HashMap<>();
            countOpen(structure, lacking);
            countOpen(crater, lacking);
            for (Map.Entry<Item, Integer> entry : lacking.entrySet()) {
                Item item = entry.getKey();
                int want = entry.getValue() - HouseholdChests.howManyInSack(who, stack -> stack.is(item));
                if (want > 0) HouseholdChests.takeFromBoxN(who, box, stack -> stack.is(item), want);
            }
        }
        unreached.removeAll(chestWanted);
        chestTarget = null;
        walk.anew(now);
    }

    /** What the blast knocked out lies in the damaged area: he picks up the drops he can put back first. */
    private boolean collectDrop(BoryaEntity who, ServerLevel world, long now) {
        if (dropTarget == null || !dropTarget.isAlive()) {
            dropTarget = null;
            if (now < nextDropScan) return false;
            nextDropScan = now + DROP_SCAN_PERIOD;
            AABB area = new AABB(minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1).inflate(1.0);
            double nearest = Double.MAX_VALUE;
            for (ItemEntity drop : world.getEntitiesOfClass(ItemEntity.class, area, this::wantedDrop)) {
                double distance = who.distanceToSqr(drop);
                if (distance < nearest) {
                    nearest = distance;
                    dropTarget = drop;
                }
            }
            if (dropTarget == null) return false;
            walk.anew(now);
        }
        if (!walk.alongWillReach(who, dropTarget.blockPosition(), 1.5)) {
            if (walk.notLeftPlace(now)) giveUpDrop(now);
            return true;
        }
        walk.stop(who);
        if (!dropTarget.hasPickUpDelay() && !who.pull(dropTarget)) giveUpDrop(now);
        else if (!dropTarget.isAlive()) dropTarget = null;
        return true;
    }

    private boolean wantedDrop(ItemEntity drop) {
        return drop.isAlive() && !(drop.getOwner() instanceof Player) && needed(drop.getItem().getItem());
    }

    private void giveUpDrop(long now) {
        dropTarget = null;
        nextDropScan = now + DROP_SCAN_PERIOD * 5;
        walk.anew(now);
    }

    private boolean needed(Item item) {
        for (Cell cell : structure) if (!cell.done && itemOf(blockOf(cell.state)) == item) return true;
        for (Cell cell : crater) if (!cell.done && itemOf(blockOf(cell.state)) == item) return true;
        return false;
    }

    /** Best effort: the cells he left (no way there, no material, stuck) stay holes, and one line says so. */
    private void finish(BoryaEntity who, Player player) {
        int left = holes(who, structure) + holes(who, crater);
        List<Item> lacking = lacking(who);
        // What a chest held but he couldn't get to is not "ran out of": the line says he didn't reach the chest.
        List<Item> notReached = lacking.stream().filter(unreached::contains).toList();
        lacking.removeAll(notReached);
        crater.clear();
        structure.clear();
        unreached.clear();
        toldNoChest = false;
        accepted = false;
        offered = false;
        paused = false;
        nextOffer = who.level().getGameTime() + RETRY_DELAY;
        String line = left > 0 ? "mcfriend.repair.partly" : "mcfriend.repair.done";
        if (player != null) player.displayClientMessage(!notReached.isEmpty()
            ? Component.translatable("mcfriend.repair.unreached", spent, names(notReached))
            : lacking.isEmpty() ? Component.translatable(line, spent)
            : Component.translatable("mcfriend.repair.missing", spent, names(lacking)), true);
        McFriend.LOGGER.info("Боря: ремонт — закончил, блоков {}, не вышло {}{}{}", spent, left,
            lacking.isEmpty() ? "" : ", не хватило " + lacking.stream().map(BuiltInRegistries.ITEM::getKey).toList(),
            notReached.isEmpty() ? "" : ", не добрался до сундука " + notReached.stream().map(BuiltInRegistries.ITEM::getKey).toList());
    }

    /** What the holes he left need and he has none of in the bag (no door item): the end line names it. */
    private List<Item> lacking(BoryaEntity who) {
        List<Item> lacking = new ArrayList<>();
        for (List<Cell> cells : List.of(structure, crater)) {
            for (Cell cell : cells) {
                Item item = itemOf(blockOf(cell.state));
                if (cell.done || item == null || lacking.contains(item) || !who.level().isLoaded(cell.pos)
                    || !who.level().getBlockState(cell.pos).isAir()) continue;
                if (HouseholdChests.howManyInSack(who, stack -> stack.is(item)) <= 0) lacking.add(item);
            }
        }
        return lacking;
    }

    private static Component names(List<Item> items) {
        MutableComponent names = Component.empty();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) names.append(", ");
            names.append(new ItemStack(items.get(i)).getHoverName());
        }
        return names;
    }

    private static int holes(BoryaEntity who, List<Cell> cells) {
        int holes = 0;
        for (Cell cell : cells) if (who.level().isLoaded(cell.pos) && who.level().getBlockState(cell.pos).isAir()) holes++;
        return holes;
    }

    private void beginOffer(UUID who, long now) {
        requester = who;
        offered = true;
        accepted = false;
        paused = false;
        reviewUntil = now + OFFER_DURATION;
    }

    /** Nobody answered the offer, or the player left: the damage stays pending, Borya asks again after {@code again}. */
    private void withdrawOffer(long now, long again) {
        offered = false;
        requester = null;
        nextOffer = now + again;
    }

    private void discard(long now) {
        offered = false;
        accepted = false;
        paused = false;
        crater.clear();
        structure.clear();
        unreached.clear();
        toldNoChest = false;
        requester = null;
        nextOffer = now + RETRY_DELAY;
    }

    /**
     * Explosion hook, before the blast removes its blocks: for every Borya whose home is near, the states of the
     * blown spots inside his repair zone. Only the explosion's own block list counts, so blocks a player mined are
     * never "restored".
     */
    public static List<Blast> beforeBlast(ServerLevel world, Vec3 center, List<BlockPos> blown) {
        if (blown.isEmpty()) return null;
        List<Blast> homes = null;
        AABB around = new AABB(BlockPos.containing(center)).inflate(BORYA_SEARCH);
        for (BoryaEntity who : world.getEntitiesOfClass(BoryaEntity.class, around, BoryaEntity::isAlive)) {
            HomeMemory.Home home = who.home().home();
            if (home == null || !nearHome(home, center)) continue;
            Map<BlockPos, BlockState> before = new LinkedHashMap<>();
            for (BlockPos pos : blown) {
                if (before.size() >= BLAST_LIMIT) break;
                if (!world.isLoaded(pos) || !inRepairZone(home, pos)) continue;
                BlockState state = world.getBlockState(pos);
                if (notGround(world, home, pos, state)) continue;
                // Farmland or a TNT block in the ground outside the walls goes back as dirt: left open, its spot
                // stayed a hole in the top ground layer (in front of the doorway a 2-block step, F2). With the floor
                // at the grass level (home bottom one below it) that layer is the topGroundLayer: there it counts
                // when it lies on the ground (F-a) - a TNT block standing on a plank floor stays out.
                boolean topGround = pos.getY() <= home.lower() + 1 && terrain(world.getBlockState(pos.below()).getBlock());
                if ((groundAround(home, pos) && !insideWalls(home, pos) || topGround)
                    && (state.getBlock() instanceof FarmBlock || state.getBlock() instanceof TntBlock)) {
                    state = Blocks.DIRT.defaultBlockState();
                }
                if (!allowed(world, pos, state)) continue;
                if (secondPart(state)) {
                    // The door's lower half or the bed's foot falls with it even when the blast didn't reach it.
                    BlockPos first = firstPartPos(pos, state);
                    BlockState firstState = world.getBlockState(first);
                    if (firstState.is(state.getBlock()) && !secondPart(firstState) && inRepairZone(home, first)) {
                        before.putIfAbsent(first.immutable(), firstState);
                    }
                    continue;
                }
                before.put(pos.immutable(), state);
            }
            if (before.isEmpty()) continue;
            if (homes == null) homes = new ArrayList<>();
            homes.add(new Blast(who, before));
        }
        return homes;
    }

    /** Explosion hook, after the blast: the remembered spots it turned to air become repair cells. */
    public static void afterBlast(ServerLevel world, List<Blast> homes) {
        for (Blast blast : homes) {
            Map<BlockPos, BlockState> lost = new LinkedHashMap<>();
            blast.before().forEach((pos, state) -> {
                if (world.getBlockState(pos).isAir()) lost.put(pos, state);
            });
            if (!lost.isEmpty() && blast.who().isAlive()) blast.who().homeRepair().recordBlast(blast.who(), lost);
        }
    }

    private static boolean nearHome(HomeMemory.Home home, Vec3 at) {
        return BoryaBed.inHome(home, BlockPos.containing(at)) || BlockStock.offFromEdgeHome(home, at.x, at.z) <= BLAST_RADIUS;
    }

    void recordBlast(BoryaEntity who, Map<BlockPos, BlockState> lost) {
        HomeMemory.Home home = who.home().home();
        if (home == null) return;
        boolean merge = offered || accepted || paused || remaining() > 0;
        if (merge) {
            // A second blast joins the open job; a spot blown again keeps its newest state.
            crater.removeIf(cell -> lost.containsKey(cell.pos));
            structure.removeIf(cell -> lost.containsKey(cell.pos));
        } else {
            ci = false;
            crater.clear();
            structure.clear();
            resetBounds();
        }
        for (Map.Entry<BlockPos, BlockState> entry : lost.entrySet()) {
            if (crater.size() + structure.size() >= JOB_LIMIT) break;
            addCell(home, entry.getKey(), entry.getValue());
        }
        crater.sort(BOTTOM_UP);
        structure.sort(BOTTOM_UP);
        if (!accepted && !paused) pendingUntil = who.level().getGameTime() + PENDING_DURATION;
        McFriend.LOGGER.info("Боря: ремонт — {} повреждение дома от взрыва, осталось блоков {}", merge ? "добавил" : "запомнил", remaining());
    }

    private void addCell(HomeMemory.Home home, BlockPos pos, BlockState blown) {
        BlockState state = fillState(blown);
        Block block = state.getBlock();
        if (itemOf(block) == null) return;
        Cell cell = new Cell(pos.immutable(), NbtUtils.writeBlockState(state));
        if (craterCell(block, pos, home)) crater.add(cell);
        else structure.add(cell);
        include(pos);
    }

    /** The damage one blast did to one Borya's home: blown spots with their states before the blast. */
    public record Blast(BoryaEntity who, Map<BlockPos, BlockState> before) {
    }

    // AUDIT-0061: at most MARK_CELLS open cells get particles per mark (every 10 ticks), the next ones in turn.
    private void mark(ServerLevel world, ServerPlayer player) {
        if (player == null) return;
        List<Cell> open = new ArrayList<>();
        for (Cell cell : structure) if (!cell.done) open.add(cell);
        for (Cell cell : crater) if (!cell.done) open.add(cell);
        int count = Math.min(MARK_CELLS, open.size());
        for (int i = 0; i < count; i++) show(world, player, open.get((markFrom + i) % open.size()));
        markFrom = open.isEmpty() ? 0 : (markFrom + count) % open.size();
        world.sendParticles(player, ParticleTypes.HAPPY_VILLAGER, false, minX, minY + 0.2, minZ, 3, 0.1, 0.1, 0.1, 0);
        world.sendParticles(player, ParticleTypes.HAPPY_VILLAGER, false, maxX + 1, maxY + 0.2, maxZ + 1, 3, 0.1, 0.1, 0.1, 0);
    }

    private static void show(ServerLevel world, ServerPlayer player, Cell cell) {
        if (cell.done) return;
        world.sendParticles(player, ParticleTypes.HAPPY_VILLAGER, false,
            cell.pos.getX() + 0.5, cell.pos.getY() + 0.65, cell.pos.getZ() + 0.5, 4, 0.2, 0.22, 0.2, 0);
    }

    private ServerPlayer requester(ServerLevel world) {
        if (requester == null) return null;
        Player player = world.getPlayerByUUID(requester);
        return player instanceof ServerPlayer serverPlayer ? serverPlayer : null;
    }

    private static boolean nearby(BoryaEntity who, Player player) {
        return player != null && player.isAlive() && !player.isSpectator() && !who.refusesHelp(player)
            && who.distanceToSqr(player) <= 144;
    }

    private static boolean eligible(BoryaEntity who, Player player) {
        return nearby(who, player) && mayRepair(who);
    }

    /** Borya's side of the job: free to work, no fight, room in the bag, mob griefing on. */
    private static boolean mayRepair(BoryaEntity who) {
        return HouseholdChests.mayWork(who) && !who.enemy().alert() && !who.hasBagOverflow()
            && who.level().getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING);
    }

    /** The player is still at the damaged spot: within 12 blocks of it, wherever Borya is right now. */
    private boolean atDamage(BoryaEntity who, Player player) {
        return player != null && player.isAlive() && !player.isSpectator() && !who.refusesHelp(player)
            && new AABB(minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1).inflate(12).contains(player.position());
    }

    static boolean allowed(ServerLevel world, BlockPos pos, BlockState state) {
        if (state.isAir() || !state.getFluidState().isEmpty()) return false;
        // A bed's block entity holds nothing but its colour, so a bed is restored like any other block.
        if (!(state.getBlock() instanceof BedBlock) && (state.hasBlockEntity() || world.getBlockEntity(pos) != null)) return false;
        if (state.getBlock() instanceof FarmBlock || state.getBlock() instanceof CropBlock || state.getBlock() instanceof StemBlock) return false;
        if (state.is(Blocks.FARMLAND) || state.is(Blocks.CHEST) || state.is(Blocks.BARREL) || state.is(Blocks.TRAPPED_CHEST)) return false;
        // TNT the blast set off is gone on purpose; putting it back would arm the next blast.
        if (state.getBlock() instanceof TntBlock) return false;
        return !state.getCollisionShape(world, pos).isEmpty() || state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK);
    }

    /**
     * What goes back for a blown block: grass, podzol, mycelium and a path can't be had without Silk Touch (they
     * drop dirt), so dirt goes back there - the grass grows over it again. Before, the crater's top layer waited
     * for grass blocks forever and the job never ended. A filled cauldron and a composter go back empty: he pays
     * with the empty block's item, so the lava, water, powder snow or bone meal in them would be free.
     */
    static BlockState fillState(BlockState state) {
        Block block = state.getBlock();
        if (block == Blocks.GRASS_BLOCK || block == Blocks.PODZOL || block == Blocks.MYCELIUM || block == Blocks.DIRT_PATH) {
            return Blocks.DIRT.defaultBlockState();
        }
        // Water, lava and powder snow cauldrons are blocks of their own with the item of the empty one.
        if (block.asItem() == Items.CAULDRON) return Blocks.CAULDRON.defaultBlockState();
        if (block == Blocks.COMPOSTER) return Blocks.COMPOSTER.defaultBlockState();
        return justPlanted(state);
    }

    /**
     * A plant he pays one seed for goes back just planted: a ripe one would be a harvest out of nothing. The other
     * crops never get here ({@link #allowed}: crop blocks, or nothing to bump into).
     */
    static BlockState justPlanted(BlockState state) {
        if (state.is(Blocks.COCOA)) return state.setValue(CocoaBlock.AGE, 0);
        if (state.is(Blocks.PITCHER_CROP)) return state.setValue(PitcherCropBlock.AGE, 0);
        return state;
    }

    /**
     * A crater cell: any solid cell of the ground just outside the walls, and ground (terrain) under the house up to
     * its lowest level. The log line names the kind ("воронка" / "стена"); under a plank floor the ground at the
     * zone's lowest level used to count as wall.
     */
    static boolean craterCell(Block block, BlockPos pos, HomeMemory.Home home) {
        return groundAround(home, pos) && !insideWalls(home, pos) || topGroundLayer(home, pos)
            || terrain(block) && pos.getY() <= home.lower();
    }

    static boolean terrain(Block block) {
        return block == Blocks.DIRT || block == Blocks.GRASS_BLOCK || block == Blocks.COARSE_DIRT || block == Blocks.PODZOL
            || block == Blocks.ROOTED_DIRT || block == Blocks.MUD || block == Blocks.CLAY || block == Blocks.SAND
            || block == Blocks.RED_SAND || block == Blocks.GRAVEL || block == Blocks.STONE || block == Blocks.DEEPSLATE
            || block == Blocks.ANDESITE || block == Blocks.DIORITE || block == Blocks.GRANITE || block == Blocks.TUFF;
    }

    private static boolean insideZone(ServerLevel world, HomeMemory.Home home, BlockPos pos, Player player) {
        if (!world.isLoaded(pos) || !world.getWorldBorder().isWithinBounds(pos) || !inRepairZone(home, pos)) return false;
        return player == null || world.mayInteract(player, pos);
    }

    private boolean inBounds(BlockPos pos) {
        return pos.getX() >= minX && pos.getX() <= maxX && pos.getY() >= minY && pos.getY() <= maxY
            && pos.getZ() >= minZ && pos.getZ() <= maxZ;
    }

    private void resetBounds() {
        minX = minY = minZ = Integer.MAX_VALUE;
        maxX = maxY = maxZ = Integer.MIN_VALUE;
    }

    private void include(BlockPos pos) {
        minX = Math.min(minX, pos.getX());
        minY = Math.min(minY, pos.getY());
        minZ = Math.min(minZ, pos.getZ());
        maxX = Math.max(maxX, pos.getX());
        maxY = Math.max(maxY, pos.getY());
        maxZ = Math.max(maxZ, pos.getZ());
    }

    private static int[] homeBox(HomeMemory.Home home) {
        float[] xs = home.cornerX();
        float[] zs = home.cornerZ();
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (int i = 0; i < xs.length; i++) {
            minX = Math.min(minX, (int) Math.floor(xs[i]));
            maxX = Math.max(maxX, (int) Math.ceil(xs[i]));
            minZ = Math.min(minZ, (int) Math.floor(zs[i]));
            maxZ = Math.max(maxZ, (int) Math.ceil(zs[i]));
        }
        if (xs.length < 3) {
            minX = (int) Math.floor(home.x()) - 8;
            maxX = (int) Math.ceil(home.x()) + 8;
            minZ = (int) Math.floor(home.z()) - 8;
            maxZ = (int) Math.ceil(home.z()) + 8;
        }
        // With the ground just outside the walls (groundAround).
        return new int[]{minX - GROUND_MARGIN, home.lower() - CRATER_DEPTH, minZ - GROUND_MARGIN,
            maxX + GROUND_MARGIN, home.top(), maxZ + GROUND_MARGIN};
    }

    private static int open(List<Cell> cells) {
        int n = 0;
        for (Cell cell : cells) if (!cell.done) n++;
        return n;
    }

    private static void spend(BoryaEntity who, Item item, int count) {
        Container bag = who.bag();
        for (int slot = 0; slot < bag.getContainerSize() && count > 0; slot++) {
            ItemStack stack = bag.getItem(slot);
            if (!stack.is(item)) continue;
            int taken = Math.min(count, stack.getCount());
            bag.removeItem(slot, taken);
            count -= taken;
        }
    }

    /** How many items the state stands for: two for a double slab, the count of candles, pickles, eggs or snow layers. */
    static int units(BlockState state) {
        if (state.hasProperty(BlockStateProperties.SLAB_TYPE)) return state.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE ? 2 : 1;
        if (state.hasProperty(BlockStateProperties.CANDLES)) return state.getValue(BlockStateProperties.CANDLES);
        if (state.hasProperty(BlockStateProperties.PICKLES)) return state.getValue(BlockStateProperties.PICKLES);
        if (state.hasProperty(BlockStateProperties.EGGS)) return state.getValue(BlockStateProperties.EGGS);
        if (state.is(Blocks.SNOW) && state.hasProperty(BlockStateProperties.LAYERS)) return state.getValue(BlockStateProperties.LAYERS);
        return 1;
    }

    static BlockState withUnits(BlockState state, int count) {
        if (count >= units(state)) return state;
        if (state.hasProperty(BlockStateProperties.SLAB_TYPE)) return state.setValue(BlockStateProperties.SLAB_TYPE, SlabType.BOTTOM);
        if (state.hasProperty(BlockStateProperties.CANDLES)) return state.setValue(BlockStateProperties.CANDLES, count);
        if (state.hasProperty(BlockStateProperties.PICKLES)) return state.setValue(BlockStateProperties.PICKLES, count);
        if (state.hasProperty(BlockStateProperties.EGGS)) return state.setValue(BlockStateProperties.EGGS, count);
        if (state.is(Blocks.SNOW) && state.hasProperty(BlockStateProperties.LAYERS)) return state.setValue(BlockStateProperties.LAYERS, count);
        return state;
    }

    /** The upper half of a door or the head of a bed: placed together with its first part. */
    static boolean secondPart(BlockState state) {
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            return state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER;
        }
        return state.getBlock() instanceof BedBlock && state.getValue(BedBlock.PART) == BedPart.HEAD;
    }

    /** Where the first part of a two-block state is, seen from its second part. */
    static BlockPos firstPartPos(BlockPos pos, BlockState state) {
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) return pos.below();
        return pos.relative(state.getValue(BedBlock.FACING).getOpposite());
    }

    static BlockPos otherPart(BlockPos pos, BlockState state) {
        // Just planted it is one block high, the upper half grows later.
        if (state.is(Blocks.PITCHER_CROP)) return null;
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) return pos.above();
        if (state.getBlock() instanceof BedBlock) return pos.relative(state.getValue(BedBlock.FACING));
        return null;
    }

    static BlockState otherState(BlockState state) {
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            return state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER);
        }
        return state.setValue(BedBlock.PART, BedPart.HEAD);
    }

    private static Item itemOf(Block block) {
        if (block == null) return null;
        Item item = block.asItem();
        if (item == null || (item == Blocks.AIR.asItem() && block != Blocks.AIR)) return null;
        return item;
    }

    /** Inside the walls, or the ground just outside them ({@link #groundAround}, {@link #topGroundLayer}). */
    static boolean inRepairZone(HomeMemory.Home home, BlockPos p) {
        return insideWalls(home, p) || groundAround(home, p) || topGroundLayer(home, p);
    }

    /**
     * The layer one above the zone's lowest level just outside the walls: with the floor at the grass level (home
     * bottom one below it) this is the top ground layer outside (G5). It used to be outside the zone, so blown grass,
     * farmland and TNT there were never recorded and a 1-deep pit stayed along the wall.
     */
    static boolean topGroundLayer(HomeMemory.Home home, BlockPos p) {
        if (p.getY() != home.lower() + 1 || home.cornerX().length < 3 || insideWalls(home, p)) return false;
        return BlockStock.offFromEdgeHome(home, p.getX() + 0.5, p.getZ() + 0.5) <= GROUND_MARGIN;
    }

    /**
     * In the topGroundLayer only the ground itself counts: terrain, farmland or TNT lying on terrain. With the floor
     * one above the home bottom that layer is the yard: a fence, a plank path or a TNT block on planks stays out.
     */
    private static boolean notGround(ServerLevel world, HomeMemory.Home home, BlockPos pos, BlockState state) {
        if (!topGroundLayer(home, pos)) return false;
        Block block = state.getBlock();
        boolean ground = terrain(block) || block instanceof FarmBlock || block instanceof TntBlock;
        return !ground || !terrain(world.getBlockState(pos.below()).getBlock());
    }

    /**
     * Ground just outside the walls, down to the crater depth and up to the floor level: a blast hole in front of
     * the doorway or under a wall gap. Left open, he could not step from there into the house (a 2-3 block climb),
     * so the doorway and the gap stayed open and the home chest out of reach.
     */
    static boolean groundAround(HomeMemory.Home home, BlockPos p) {
        if (p.getY() < home.lower() - CRATER_DEPTH || p.getY() > home.lower() || home.cornerX().length < 3) return false;
        return BlockStock.offFromEdgeHome(home, p.getX() + 0.5, p.getZ() + 0.5) <= GROUND_MARGIN;
    }

    private static boolean insideWalls(HomeMemory.Home home, BlockPos p) {
        if (p.getY() < home.lower() - CRATER_DEPTH || p.getY() > home.top()) return false;
        float[] x = home.cornerX();
        float[] z = home.cornerZ();
        int n = x.length;
        double px = p.getX() + 0.5;
        double pz = p.getZ() + 0.5;
        if (n < 3) return false;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            if ((x[j] - x[i]) * (pz - z[i]) - (z[j] - z[i]) * (px - x[i]) < -1.0E-9) return false;
        }
        return true;
    }

    private static String id(BlockState state) {
        ResourceLocation key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return key == null ? "minecraft:air" : key.toString();
    }

    private static Block blockOf(CompoundTag state) {
        if (state == null) return null;
        String name = state.getString("Name");
        if (name.isEmpty()) name = state.getString("B");
        ResourceLocation key = ResourceLocation.tryParse(name);
        return key == null ? null : BuiltInRegistries.BLOCK.get(key);
    }

    private static BlockState readState(ServerLevel world, CompoundTag state) {
        if (state != null && state.contains("Name")) {
            BlockState restored = NbtUtils.readBlockState(world.registryAccess().lookupOrThrow(Registries.BLOCK), state);
            if (!restored.isAir()) return restored;
        }
        Block block = blockOf(state);
        return block == null ? Blocks.AIR.defaultBlockState() : block.defaultBlockState();
    }

    private static CompoundTag readStateTag(CompoundTag cell) {
        if (cell.contains("S")) return cell.getCompound("S");
        CompoundTag state = new CompoundTag();
        state.putString("Name", cell.getString("B"));
        return state;
    }

    private static ListTag writeCells(List<Cell> cells) {
        ListTag list = new ListTag();
        for (Cell cell : cells) {
            CompoundTag tag = new CompoundTag();
            tag.putLong("P", cell.pos.asLong());
            tag.put("S", cell.state);
            tag.putBoolean("D", cell.done);
            list.add(tag);
        }
        return list;
    }

    private static void readCells(ListTag list, List<Cell> cells, Set<BlockPos> seen) {
        for (int i = 0; i < list.size() && seen.size() < JOB_LIMIT; i++) {
            CompoundTag tag = list.getCompound(i);
            BlockPos pos = BlockPos.of(tag.getLong("P"));
            if (!seen.add(pos)) continue;
            Cell cell = new Cell(pos, readStateTag(tag));
            cell.done = tag.getBoolean("D");
            cells.add(cell);
        }
    }

    private static final class Cell {
        final BlockPos pos;
        final CompoundTag state;
        boolean done;
        boolean skip;
        long waitUntil;
        int failures;
        int walkFailures;
        boolean steppedAside;

        Cell(BlockPos pos, CompoundTag state) {
            this.pos = pos;
            this.state = state;
        }
    }
}
