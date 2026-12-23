package net.donila.friend.task;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.donila.friend.McFriend;
import net.donila.friend.box.Box;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.home.BoryaBed;
import net.donila.friend.home.HomeMemory;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.block.FarmlandBlock;
import net.minecraft.block.StemBlock;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Item;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.nbt.NbtList;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.TranslatableText;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.registry.Registry;
import net.minecraft.world.GameRules;
import net.minecraft.world.event.GameEvent;

/** Restores a confirmed blast site from a bounded pre-explosion snapshot. */
public final class HomeRepair implements Task {
    static final int SNAPSHOT_LIMIT = 512;
    static final int SNAPSHOT_PERIOD = 40;
    static final int BLAST_RADIUS = 8;
    static final int CRATER_DEPTH = 4;
    static final long OFFER_DURATION = 20 * 20L;
    static final long RETRY_DELAY = 20 * 30L;
    private final TowardTheChest walk = new TowardTheChest(16.0);
    private final Map<Long, NbtCompound> snapshot = new LinkedHashMap<>();
    private final List<Cell> crater = new ArrayList<>();
    private final List<Cell> structure = new ArrayList<>();
    private UUID requester;
    private boolean offered;
    private boolean accepted;
    private boolean paused;
    private boolean ci;
    private boolean frozen;
    private long reviewUntil;
    private long nextOffer;
    private long nextSnapshot;
    private long nextPlacement;
    private long lastBlast = -1L;
    private int minX, minY, minZ, maxX, maxY, maxZ;
    private int spent;
    private BlockPos chestTarget;

    public void offer(BoryaEntity who) {
        if (!(who.getEntityWorld() instanceof ServerWorld)) return;
        ServerWorld world = (ServerWorld) who.getEntityWorld();
        long now = world.getTime();
        HomeMemory.Home home = who.home().home();
        boolean blast = home != null && heardBlast(who, world, home, now);
        if (blast) frozen = true;
        if (home != null && !frozen && remaining() == 0 && !offered && !accepted && !paused && now >= nextSnapshot) {
            capture(world, home);
            nextSnapshot = now + SNAPSHOT_PERIOD;
        }
        if (accepted && !paused) return;
        if (offered || paused) {
            ServerPlayerEntity player = requester(world);
            if (offered && reviewUntil <= 0L) reviewUntil = now + OFFER_DURATION;
            if (!ci && (!eligible(who, player) || (!paused && now >= reviewUntil))) {
                if (!paused) discard(now);
                return;
            }
            if (now % 10 == 0) mark(world, player);
            return;
        }
        if (home == null || now < nextOffer || now % 10 != 0) return;
        if (remaining() == 0) {
            if (!frozen) return;
            if (!detect(world, home, null)) {
                if (!ci && !blast) frozen = false;
                return;
            }
        }
        PlayerEntity nearby = HouseholdChests.playerNearby(who, 12);
        if (!(nearby instanceof ServerPlayerEntity) || !eligible(who, (ServerPlayerEntity) nearby)) return;
        ServerPlayerEntity player = (ServerPlayerEntity) nearby;
        if (!who.answer2(McFriend.id("repair_offer"), player)) return;
        lastBlast = now;
        beginOffer(player.getUuid(), now);
        player.sendMessage(new TranslatableText("mcfriend.repair.offer", remaining()), false);
    }

    public boolean interact(BoryaEntity who, PlayerEntity player) {
        if ((!offered && !paused && !accepted) || requester == null || !player.getUuid().equals(requester)) return false;
        ServerWorld world = (ServerWorld) who.getEntityWorld();
        long now = world.getTime();
        if (player.isSneaking()) {
            if (accepted || paused) {
                paused = true;
                accepted = false;
                player.sendMessage(new TranslatableText("mcfriend.repair.paused", remaining()), true);
            } else {
                discard(now);
                player.sendMessage(new TranslatableText("mcfriend.repair.declined"), true);
            }
            return true;
        }
        if (paused) {
            if (!eligible(who, player)) return true;
            paused = false;
            accepted = true;
            reviewUntil = now + 20 * 180L;
            player.sendMessage(new TranslatableText("mcfriend.repair.resumed", remaining()), true);
            return true;
        }
        if (accepted) return true;
        if (now >= reviewUntil || !eligible(who, player) || remaining() == 0) {
            discard(now);
            player.sendMessage(new TranslatableText("mcfriend.repair.changed"), true);
        } else {
            accepted = true;
            offered = false;
            reviewUntil = now + 20 * 180L;
            spent = 0;
        }
        return true;
    }

    public void save(NbtCompound tag) {
        if (snapshot.isEmpty() && crater.isEmpty() && structure.isEmpty()) return;
        NbtCompound repair = new NbtCompound();
        repair.putBoolean("Offered", offered);
        repair.putBoolean("Accepted", accepted);
        repair.putBoolean("Paused", paused);
        repair.putBoolean("Ci", ci);
        repair.putBoolean("Frozen", frozen);
        repair.putLong("ReviewUntil", reviewUntil);
        repair.putInt("Spent", spent);
        repair.putIntArray("Bounds", new int[]{minX, minY, minZ, maxX, maxY, maxZ});
        if (requester != null) repair.putUuid("Who", requester);
        NbtList snap = new NbtList();
        snapshot.forEach((pos, id) -> {
            NbtCompound cell = new NbtCompound();
            cell.putLong("P", pos);
            cell.put("S", id);
            snap.add(cell);
        });
        repair.put("Snapshot", snap);
        repair.put("Crater", writeCells(crater));
        repair.put("Structure", writeCells(structure));
        tag.put("HomeRepair", repair);
    }

    public void load(NbtCompound tag) {
        snapshot.clear();
        crater.clear();
        structure.clear();
        offered = accepted = paused = ci = frozen = false;
        requester = null;
        spent = 0;
        if (!tag.contains("HomeRepair")) return;
        NbtCompound repair = tag.getCompound("HomeRepair");
        offered = repair.getBoolean("Offered");
        accepted = repair.getBoolean("Accepted");
        paused = repair.getBoolean("Paused");
        ci = repair.getBoolean("Ci");
        reviewUntil = repair.getLong("ReviewUntil");
        spent = repair.getInt("Spent");
        int[] bounds = repair.getIntArray("Bounds");
        if (bounds.length == 6) {
            minX = bounds[0]; minY = bounds[1]; minZ = bounds[2];
            maxX = bounds[3]; maxY = bounds[4]; maxZ = bounds[5];
        }
        if (repair.containsUuid("Who")) requester = repair.getUuid("Who");
        NbtList snap = repair.getList("Snapshot", 10);
        for (int i = 0; i < snap.size() && snapshot.size() < SNAPSHOT_LIMIT; i++) {
            NbtCompound cell = snap.getCompound(i);
            snapshot.put(cell.getLong("P"), readStateTag(cell));
        }
        readCells(repair.getList("Crater", 10), crater);
        readCells(repair.getList("Structure", 10), structure);
        frozen = repair.getBoolean("Frozen") || !snapshot.isEmpty();
        if (accepted && reviewUntil <= 0L) {
            accepted = false;
            paused = remaining() > 0;
        } else if (accepted) {
            paused = false;
        }
    }

    public boolean captureCi(BoryaEntity who) {
        if (!(who.getEntityWorld() instanceof ServerWorld)) return false;
        ServerWorld world = (ServerWorld) who.getEntityWorld();
        HomeMemory.Home home = who.home().home();
        if (home == null) return false;
        ci = true;
        frozen = true;
        capture(world, home);
        return !snapshot.isEmpty();
    }

    public boolean prepareCi(BoryaEntity who, ServerPlayerEntity player) {
        if (!(who.getEntityWorld() instanceof ServerWorld)) return false;
        ServerWorld world = (ServerWorld) who.getEntityWorld();
        HomeMemory.Home home = who.home().home();
        if (home == null) return false;
        ci = true;
        frozen = true;
        if (snapshot.isEmpty()) capture(world, home);
        if (!detect(world, home, player)) return false;
        beginOffer(player == null ? who.getUuid() : player.getUuid(), world.getTime());
        return true;
    }

    public boolean acceptCi(BoryaEntity who) {
        if (remaining() == 0) return false;
        ci = true;
        accepted = true;
        offered = false;
        paused = false;
        reviewUntil = who.getEntityWorld().getTime() + 20 * 180L;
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
        reviewUntil = who.getEntityWorld().getTime() + 20 * 180L;
        return true;
    }

    public String status() {
        return "remaining=" + remaining()
            + " crater=" + open(crater)
            + " structure=" + open(structure)
            + " spent=" + spent
            + " accepted=" + accepted
            + " paused=" + paused
            + " bounds=" + minX + "," + minY + "," + minZ + ":" + maxX + "," + maxY + "," + maxZ;
    }

    public int remaining() {
        return open(crater) + open(structure);
    }

    @Override public String name() { return "чинит дом"; }
    @Override public int rank() { return 14; }
    @Override public boolean claims(BoryaEntity who) { return accepted && !paused && remaining() > 0; }

    @Override
    public void begin(BoryaEntity who) {
        long now = who.getEntityWorld().getTime();
        walk.anew(now);
        nextPlacement = now;
        chestTarget = null;
    }

    @Override
    public void tick(BoryaEntity who) {
        ServerWorld world = (ServerWorld) who.getEntityWorld();
        long now = world.getTime();
        HomeMemory.Home home = who.home().home();
        PlayerEntity player = ci ? null : requester(world);
        if (accepted && reviewUntil <= 0L) reviewUntil = now + 20 * 180L;
        if (home == null || (!ci && !eligible(who, player)) || now >= reviewUntil) {
            if (!ci) {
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
        Cell next = pick(world, structure);
        boolean craterPass = false;
        if (next == null) {
            next = pick(world, crater);
            craterPass = next != null;
        }
        if (next == null) {
            if (needsChest(who, world)) return;
            reportMissing(player, now);
            return;
        }
        if (!walk.alongWillReach(who, next.pos, 1.8)) {
            if (walk.notLeftPlace(now)) next.skip = true;
            return;
        }
        walk.stop(who);
        if (now < nextPlacement || !world.getOtherEntities(who, new net.minecraft.util.math.Box(next.pos), entity -> entity instanceof LivingEntity).isEmpty()) return;
        place(who, world, player, next, craterPass);
    }

    @Override public boolean done(BoryaEntity who) { return !accepted || paused; }

    @Override
    public void end(BoryaEntity who) {
        walk.stop(who);
        chestTarget = null;
    }

    private void capture(ServerWorld world, HomeMemory.Home home) {
        snapshot.clear();
        int[] box = homeBox(home);
        for (BlockPos pos : BlockPos.iterate(box[0], box[1], box[2], box[3], box[4], box[5])) {
            if (snapshot.size() >= SNAPSHOT_LIMIT) break;
            if (!world.isChunkLoaded(pos) || !inRepairZone(home, pos)) continue;
            BlockState state = world.getBlockState(pos);
            if (!allowed(world, pos, state)) continue;
            snapshot.put(pos.asLong(), NbtHelper.fromBlockState(state));
        }
    }

    private boolean detect(ServerWorld world, HomeMemory.Home home, PlayerEntity player) {
        crater.clear();
        structure.clear();
        minX = minY = minZ = Integer.MAX_VALUE;
        maxX = maxY = maxZ = Integer.MIN_VALUE;
        for (Map.Entry<Long, NbtCompound> entry : snapshot.entrySet()) {
            BlockPos pos = BlockPos.fromLong(entry.getKey());
            if (!insideZone(world, home, pos, player)) continue;
            BlockState now = world.getBlockState(pos);
            if (!world.isAir(pos) && !now.getMaterial().isReplaceable()) continue;
            BlockState saved = readState(entry.getValue());
            Block block = saved.getBlock();
            if (block == null || block == Blocks.AIR) continue;
            Cell cell = new Cell(pos.toImmutable(), entry.getValue());
            if (craterCell(block, pos, home)) crater.add(cell);
            else structure.add(cell);
            include(pos);
        }
        return remaining() > 0;
    }

    private void prune(ServerWorld world) {
        pruneList(world, crater);
        pruneList(world, structure);
    }

    private void pruneList(ServerWorld world, List<Cell> cells) {
        for (Cell cell : cells) {
            if (cell.done) continue;
            if (!world.isChunkLoaded(cell.pos) || !inBounds(cell.pos)) {
                cell.done = true;
                continue;
            }
            BlockState now = world.getBlockState(cell.pos);
            if (!world.isAir(cell.pos) && !now.getMaterial().isReplaceable()) cell.done = true;
        }
    }

    private Cell pick(ServerWorld world, List<Cell> cells) {
        for (Cell cell : cells) {
            if (cell.done || cell.skip) continue;
            BlockState now = world.getBlockState(cell.pos);
            if (!world.isAir(cell.pos) && !now.getMaterial().isReplaceable()) {
                cell.done = true;
                continue;
            }
            return cell;
        }
        for (Cell cell : cells) cell.skip = false;
        return null;
    }

    private void place(BoryaEntity who, ServerWorld world, PlayerEntity player, Cell cell, boolean craterPass) {
        HomeMemory.Home home = who.home().home();
        if (home == null || !insideZone(world, home, cell.pos, player) || !inBounds(cell.pos)) {
            cell.done = true;
            return;
        }
        BlockState current = world.getBlockState(cell.pos);
        if (!world.isAir(cell.pos) && !current.getMaterial().isReplaceable()) {
            cell.done = true;
            return;
        }
        BlockState state = readState(cell.state);
        Block block = state.getBlock();
        if (block == null || block == Blocks.AIR) {
            cell.done = true;
            return;
        }
        Item item = block.asItem();
        int slot = materialSlot(who, item);
        if (slot < 0) {
            if (!needsChest(who, world)) cell.skip = true;
            return;
        }
        if (state.isAir() || !world.setBlockState(cell.pos, state, 3)) {
            cell.skip = true;
            return;
        }
        who.bag().removeStack(slot, 1);
        who.swingHand(Hand.MAIN_HAND);
        cell.done = true;
        spent++;
        nextPlacement = world.getTime() + 12;
        walk.anew(world.getTime());
        McFriend.LOGGER.info("Боря: ремонт — поставил {} в {} ({})", id(state), cell.pos.toShortString(), craterPass ? "воронка" : "стена");
        if (remaining() == 0) finish(who, player);
    }

    private boolean needsChest(BoryaEntity who, ServerWorld world) {
        for (Cell cell : structure) if (needFetch(who, world, cell)) return true;
        for (Cell cell : crater) if (needFetch(who, world, cell)) return true;
        return false;
    }

    private boolean needFetch(BoryaEntity who, ServerWorld world, Cell cell) {
        if (cell.done) return false;
        Block block = blockOf(cell.state);
        if (block == null) return false;
        Item item = block.asItem();
        if (HouseholdChests.howManyInSack(who, stack -> stack.getItem() == item) > 0) return false;
        BlockPos chest = HouseholdChests.foundChest(who, world, stack -> stack.getItem() == item);
        if (chest == null) return false;
        chestTarget = chest;
        return true;
    }

    private void fetch(BoryaEntity who, ServerWorld world, long now) {
        if (!walk.alongWillReach(who, chestTarget, 1.8)) {
            if (walk.notLeftPlace(now)) chestTarget = null;
            return;
        }
        walk.stop(who);
        Inventory box = Box.at(world, chestTarget);
        if (box != null) HouseholdChests.takeFromBoxN(who, box, stack -> needed(stack.getItem()), 16);
        chestTarget = null;
        walk.anew(now);
    }

    private boolean needed(Item item) {
        for (Cell cell : structure) if (!cell.done && blockOf(cell.state) != null && blockOf(cell.state).asItem() == item) return true;
        for (Cell cell : crater) if (!cell.done && blockOf(cell.state) != null && blockOf(cell.state).asItem() == item) return true;
        return false;
    }

    private void reportMissing(PlayerEntity player, long now) {
        if (player != null && now % 80 == 0) {
            player.sendMessage(new TranslatableText("mcfriend.repair.remaining", remaining()), true);
        }
    }

    private void finish(BoryaEntity who, PlayerEntity player) {
        accepted = false;
        offered = false;
        paused = false;
        frozen = false;
        nextOffer = who.getEntityWorld().getTime() + RETRY_DELAY;
        if (player != null) player.sendMessage(new TranslatableText("mcfriend.repair.done", spent), true);
        McFriend.LOGGER.info("Боря: ремонт — закончил, блоков {}", spent);
    }

    private void beginOffer(UUID who, long now) {
        requester = who;
        offered = true;
        accepted = false;
        paused = false;
        reviewUntil = now + OFFER_DURATION;
    }

    private void discard(long now) {
        offered = false;
        accepted = false;
        paused = false;
        frozen = false;
        crater.clear();
        structure.clear();
        requester = null;
        nextOffer = now + RETRY_DELAY;
    }

    private boolean heardBlast(BoryaEntity who, ServerWorld world, HomeMemory.Home home, long now) {
        return who.ears().exists(now, sound -> {
            if (!sound.thisName((RegistryEntry.Reference<GameEvent>) GameEvent.EXPLODE) || now - sound.whenName() > 40L) return false;
            if (sound.whenName() <= lastBlast) return false;
            BlockPos at = new BlockPos(sound.where());
            return BoryaBed.inHome(home, at) || BlockStock.offFromEdgeHome(home, at.getX() + 0.5, at.getZ() + 0.5) <= BLAST_RADIUS;
        });
    }

    private void mark(ServerWorld world, ServerPlayerEntity player) {
        if (player == null) return;
        for (Cell cell : structure) show(world, player, cell);
        for (Cell cell : crater) show(world, player, cell);
        world.spawnParticles(player, ParticleTypes.HAPPY_VILLAGER, false, minX, minY + 0.2, minZ, 3, 0.1, 0.1, 0.1, 0);
        world.spawnParticles(player, ParticleTypes.HAPPY_VILLAGER, false, maxX + 1, maxY + 0.2, maxZ + 1, 3, 0.1, 0.1, 0.1, 0);
    }

    private static void show(ServerWorld world, ServerPlayerEntity player, Cell cell) {
        if (cell.done) return;
        world.spawnParticles(player, ParticleTypes.HAPPY_VILLAGER, false,
            cell.pos.getX() + 0.5, cell.pos.getY() + 0.65, cell.pos.getZ() + 0.5, 4, 0.2, 0.22, 0.2, 0);
    }

    private ServerPlayerEntity requester(ServerWorld world) {
        if (requester == null) return null;
        PlayerEntity player = world.getPlayerByUuid(requester);
        return player instanceof ServerPlayerEntity ? (ServerPlayerEntity) player : null;
    }

    private static boolean eligible(BoryaEntity who, PlayerEntity player) {
        return player != null && player.isAlive() && !player.isSpectator() && !who.refusesHelp(player)
            && who.squaredDistanceTo(player) <= 144 && HouseholdChests.mayWork(who) && !who.enemy().alert() && !who.hasBagOverflow()
            && who.getEntityWorld().getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING);
    }

    static boolean allowed(ServerWorld world, BlockPos pos, BlockState state) {
        if (state.isAir() || !state.getFluidState().isEmpty()) return false;
        if (state.getBlock().hasBlockEntity() || world.getBlockEntity(pos) != null) return false;
        if (state.getBlock() instanceof FarmlandBlock || state.getBlock() instanceof CropBlock || state.getBlock() instanceof StemBlock) return false;
        if (state.isOf(Blocks.FARMLAND) || state.isOf(Blocks.CHEST) || state.isOf(Blocks.BARREL) || state.isOf(Blocks.TRAPPED_CHEST)) return false;
        return !state.getCollisionShape(world, pos).isEmpty() || state.isOf(Blocks.DIRT) || state.isOf(Blocks.GRASS_BLOCK);
    }

    static boolean craterCell(Block block, BlockPos pos, HomeMemory.Home home) {
        return terrain(block) && pos.getY() < home.lower();
    }

    static boolean terrain(Block block) {
        return block == Blocks.DIRT || block == Blocks.GRASS_BLOCK || block == Blocks.COARSE_DIRT || block == Blocks.PODZOL
            || block == Blocks.CLAY || block == Blocks.SAND || block == Blocks.RED_SAND || block == Blocks.GRAVEL
            || block == Blocks.STONE || block == Blocks.ANDESITE || block == Blocks.DIORITE || block == Blocks.GRANITE;
    }

    private static boolean insideZone(ServerWorld world, HomeMemory.Home home, BlockPos pos, PlayerEntity player) {
        if (!world.isChunkLoaded(pos) || !world.getWorldBorder().contains(pos) || !inRepairZone(home, pos)) return false;
        return player == null || world.canPlayerModifyAt(player, pos);
    }

    private boolean inBounds(BlockPos pos) {
        return pos.getX() >= minX && pos.getX() <= maxX && pos.getY() >= minY && pos.getY() <= maxY
            && pos.getZ() >= minZ && pos.getZ() <= maxZ;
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
        return new int[]{minX, home.lower() - CRATER_DEPTH, minZ, maxX, home.top(), maxZ};
    }

    private static int open(List<Cell> cells) {
        int n = 0;
        for (Cell cell : cells) if (!cell.done) n++;
        return n;
    }

    private static int materialSlot(BoryaEntity who, Item item) {
        if (item == null) return -1;
        for (int slot = 0; slot < who.bag().size(); slot++) {
            if (who.bag().getStack(slot).getItem() == item) return slot;
        }
        return -1;
    }

    static boolean inRepairZone(HomeMemory.Home home, BlockPos p) {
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
        Identifier key = Registry.BLOCK.getId(state.getBlock());
        return key == null ? "minecraft:air" : key.toString();
    }

    private static Block blockOf(NbtCompound state) {
        if (state == null) return null;
        String name = state.getString("Name");
        if (name.isEmpty()) name = state.getString("B");
        Identifier key = Identifier.tryParse(name);
        return key == null ? null : Registry.BLOCK.get(key);
    }

    private static BlockState readState(NbtCompound state) {
        if (state != null && state.contains("Name")) {
            BlockState restored = NbtHelper.toBlockState(state);
            if (!restored.isAir()) return restored;
        }
        Block block = blockOf(state);
        return block == null ? Blocks.AIR.getDefaultState() : block.getDefaultState();
    }

    private static NbtCompound readStateTag(NbtCompound cell) {
        if (cell.contains("S")) return cell.getCompound("S");
        NbtCompound state = new NbtCompound();
        state.putString("Name", cell.getString("B"));
        return state;
    }

    private static NbtList writeCells(List<Cell> cells) {
        NbtList list = new NbtList();
        for (Cell cell : cells) {
            NbtCompound tag = new NbtCompound();
            tag.putLong("P", cell.pos.asLong());
            tag.put("S", cell.state);
            tag.putBoolean("D", cell.done);
            list.add(tag);
        }
        return list;
    }

    private static void readCells(NbtList list, List<Cell> cells) {
        for (int i = 0; i < list.size(); i++) {
            NbtCompound tag = list.getCompound(i);
            Cell cell = new Cell(BlockPos.fromLong(tag.getLong("P")), readStateTag(tag));
            cell.done = tag.getBoolean("D");
            cells.add(cell);
        }
    }

    private static final class Cell {
        final BlockPos pos;
        final NbtCompound state;
        boolean done;
        boolean skip;

        Cell(BlockPos pos, NbtCompound state) {
            this.pos = pos;
            this.state = state;
        }
    }
}
