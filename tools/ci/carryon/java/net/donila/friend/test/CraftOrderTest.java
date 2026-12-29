package net.donila.friend.test;

import com.mojang.brigadier.context.CommandContext;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.BoryaSack;
import net.donila.friend.entity.ModEntities;
import net.donila.friend.home.HomeGuess;
import net.donila.friend.home.HomeMemory;
import net.donila.friend.meter.Meter;
import net.donila.friend.meter.Meters;
import net.donila.friend.task.CraftOrder;
import net.donila.friend.task.CraftPlanner;
import net.donila.friend.task.OrderQueue;
import net.donila.friend.task.OrderState;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Crafting orders on a dedicated server: the real Borya, a home chest, a crafting table and a furnace, his own task
 * scheduler. Scenarios after Sollarix {@code CraftingOrderAcceptance} (#289), for our {@code CraftOrder} /
 * {@code CraftOrderTask} / {@code CraftPlanner}:
 * <ul>
 * <li>{@code cycle}: recipes {@code cycle_self} (echo shard from an echo shard) and {@code cycle_a}/{@code cycle_b}
 * (heart of the sea and nautilus shell from each other) come from this probe's data. The planner finds no plan for
 * the self loop and only «missing: nautilus shell» for the pair, without touching its stock maps; the order then
 * gives up («Не выходит») or waits for the shell («Ждёт»), and not one item in the bag or the chest moves.</li>
 * <li>{@code piston}: redstone in the bag, a log, cobblestone and iron in the chest. He makes planks on the way and
 * puts the piston in the chest; afterwards there is exactly one piston and one plank, nothing else. His block
 * slots are empty, as on a new Borya: the fetched cobblestone must stay where the order finds it, not go to the block
 * slots ({@code BoryaSack.collectMoreBlock}).</li>
 * <li>{@code blocks}: the same piston, but eight cobblestone already lie in his block slot: he uses four of them
 * instead of waiting for cobblestone, and keeps the other four.</li>
 * <li>{@code prepare} / {@code verify}: a {@code CraftOrder} and {@code OrderQueue} NBT round trip, then an order for
 * two iron ingots left smelting in the home furnace. The harness restarts the server in between; after the restart
 * the order is still there, with the same furnace, and ends with exactly two ingots in the chest.</li>
 * </ul>
 * Each command answers at once; the result comes later in the log: {@code CI_CRAFT_ORDER_<NAME>_OK} or
 * {@code CI_CRAFT_ORDER_FAILED <stage>}.
 */
final class CraftOrderTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("mcfriend_carryon_test");
    private static final String TAG = "ci_craft_order";
    private static final String NAMESPACE = "mcfriend_carryon_test";
    private static final int FIXTURE_X = 40;
    private static final int FIXTURE_Z = 8;
    private static final int HOME_RADIUS = 6;
    private static final long ORDER_TICKS = 2400L;
    private static Watch watch;

    private CraftOrderTest() {}

    static void attach() {
        MinecraftForge.EVENT_BUS.addListener(CraftOrderTest::tick);
    }

    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("mcfriend_craft_order_test")
            .requires(source -> source.hasPermission(4))
            .then(Commands.literal("cycle").executes(context -> run(context, "CYCLE", CraftOrderTest::cycle)))
            .then(Commands.literal("piston").executes(context -> run(context, "PISTON", CraftOrderTest::piston)))
            .then(Commands.literal("blocks").executes(context -> run(context, "BLOCKS", CraftOrderTest::pistonFromBlockSlot)))
            .then(Commands.literal("prepare").executes(context -> run(context, "PREPARED", CraftOrderTest::prepare)))
            .then(Commands.literal("verify").executes(context -> run(context, "RESUMED", CraftOrderTest::verify))));
    }

    /** One scenario at a time: the setup runs in the command, the rest every server tick until it passes. */
    private static int run(CommandContext<CommandSourceStack> context, String name, Function<ServerLevel, Step> setup) {
        ServerLevel world = context.getSource().getServer().overworld();
        try {
            if (watch != null) throw new IllegalStateException("another scenario is still running: " + watch.name());
            Step step = setup.apply(world);
            watch = new Watch(name, world.getGameTime() + ORDER_TICKS, step);
            context.getSource().sendSuccess(() -> Component.literal("CI_CRAFT_ORDER_" + name + "_STARTED"), false);
            return 1;
        } catch (RuntimeException failure) {
            LOGGER.error("CI_CRAFT_ORDER_FAILED {}: {}", name, failure.getMessage(), failure);
            context.getSource().sendFailure(Component.literal("CI_CRAFT_ORDER_FAILED " + failure.getMessage()));
            return 0;
        }
    }

    private static void tick(TickEvent.ServerTickEvent event) {
        Watch running = watch;
        if (event.phase != TickEvent.Phase.END || running == null) {
            return;
        }

        ServerLevel world = event.getServer().overworld();
        try {
            if (running.step().passed(world)) {
                watch = null;
                LOGGER.info("CI_CRAFT_ORDER_{}_OK", running.name());
            } else if (world.getGameTime() > running.deadline()) {
                throw new IllegalStateException("timed out: " + running.step().state(world));
            }
        } catch (RuntimeException failure) {
            watch = null;
            LOGGER.error("CI_CRAFT_ORDER_FAILED {}: {}", running.name(), failure.getMessage(), failure);
        }
    }

    // ---- cycle ----

    private static Step cycle(ServerLevel world) {
        Map<Item, List<CraftPlanner.Way>> ways = CraftPlanner.index(world.getRecipeManager(), world.registryAccess());
        require(hasWay(ways, Items.ECHO_SHARD, "cycle_self") && hasWay(ways, Items.HEART_OF_THE_SEA, "cycle_a")
            && hasWay(ways, Items.NAUTILUS_SHELL, "cycle_b"), "cycle recipes of the probe are loaded");
        // 1.20.1: tool and armour results carry Damage:0, they still count as plain results.
        require(CraftPlanner.knows(ways, Items.IRON_PICKAXE) && CraftPlanner.knows(ways, Items.NETHERITE_PICKAXE)
            && CraftPlanner.knows(ways, Items.IRON_CHESTPLATE), "tools and armour are in the recipe index");
        Map<Item, Integer> bag = new HashMap<>(Map.of(Items.PRISMARINE_SHARD, 3));
        Map<Item, Integer> stored = new HashMap<>(Map.of(Items.CLAY_BALL, 2));
        require(new CraftPlanner(ways, bag, stored, true, true).plan(Items.ECHO_SHARD, 1) == null,
            "a recipe that needs its own output has no plan");
        CraftPlanner.Plan pair = new CraftPlanner(ways, bag, stored, true, true).plan(Items.HEART_OF_THE_SEA, 1);
        require(pair != null && !pair.complete() && pair.missing().equals(Map.of(Items.NAUTILUS_SHELL, 1))
            && pair.fetch().isEmpty(), "a two-recipe cycle only asks for the other item: " + (pair == null ? null : pair.missing()));
        require(bag.equals(Map.of(Items.PRISMARINE_SHARD, 3)) && stored.equals(Map.of(Items.CLAY_BALL, 2)),
            "planning leaves the stock maps alone");
        // The common option (cobblestone) comes first; a source the order failed to supply gives way to the next
        // option he can still get (cobbled deepslate); when every minable option failed he asks for the common one.
        Map<Item, Integer> nothing = new HashMap<>();
        CraftPlanner.Plan first = new CraftPlanner(ways, nothing, nothing, true, true).plan(Items.FURNACE, 1);
        CraftPlanner.Plan next = new CraftPlanner(ways, nothing, nothing, true, true, Set.of(), Set.of(Items.COBBLESTONE))
            .plan(Items.FURNACE, 1);
        CraftPlanner.Plan asked = new CraftPlanner(ways, nothing, nothing, true, true, Set.of(),
            Set.of(Items.COBBLESTONE, Items.COBBLED_DEEPSLATE)).plan(Items.FURNACE, 1);
        require(first != null && first.missing().equals(Map.of(Items.COBBLESTONE, 8)) && next != null
            && next.missing().equals(Map.of(Items.COBBLED_DEEPSLATE, 8)) && asked != null
            && asked.missing().equals(Map.of(Items.COBBLESTONE, 8)), "a failed source loses to the next option: "
            + (first == null ? null : first.missing()) + " / " + (next == null ? null : next.missing()) + " / "
            + (asked == null ? null : asked.missing()));

        Fixture fixture = fixture(world, false);
        fixture.who().bag().setItem(0, new ItemStack(Items.PRISMARINE_SHARD, 3));
        chest(world, fixture).setItem(0, new ItemStack(Items.CLAY_BALL, 2));
        Set<Item> watched = Set.of(Items.PRISMARINE_SHARD, Items.CLAY_BALL, Items.ECHO_SHARD, Items.HEART_OF_THE_SEA,
            Items.NAUTILUS_SHELL);
        Map<Item, Integer> before = count(world, fixture, watched);
        CraftOrder order = fixture.who().craftOrder();
        require(order.start(null, "", Items.ECHO_SHARD, 1), "self-loop order accepted");
        return new Step() {
            private boolean pairStarted;

            @Override
            public boolean passed(ServerLevel level) {
                Map<Item, Integer> now = count(level, fixture, watched);
                require(now.equals(before) && order.made() == 0, "nothing moves and nothing is made: " + now);
                if (!this.pairStarted) {
                    if (!"Не выходит".equals(order.phase())) {
                        return false;
                    }

                    require(order.active() && order.waitFor() == Items.AIR, "the self-loop order gives up and stays");
                    require(order.start(null, "", Items.HEART_OF_THE_SEA, 1), "pair-cycle order accepted");
                    this.pairStarted = true;
                    return false;
                }

                if (order.waitFor() != Items.NAUTILUS_SHELL) {
                    return false;
                }

                require(order.active() && order.waitCount() == 1 && "Ждёт".equals(order.phase()), "waits for one shell");
                order.clear();
                remove(level, fixture);
                return true;
            }

            @Override
            public String state(ServerLevel level) {
                return describe(order) + ", pair " + this.pairStarted + ", " + count(level, fixture, watched);
            }
        };
    }

    // ---- piston ----

    private static Step piston(ServerLevel world) {
        Fixture fixture = fixture(world, false);
        Container chest = chest(world, fixture);
        fixture.who().bag().setItem(0, new ItemStack(Items.REDSTONE));
        chest.setItem(0, new ItemStack(Items.OAK_LOG));
        chest.setItem(1, new ItemStack(Items.COBBLESTONE, 4));
        chest.setItem(2, new ItemStack(Items.IRON_INGOT));
        Set<Item> watched = Set.of(Items.OAK_LOG, Items.OAK_PLANKS, Items.STICK, Items.COBBLESTONE, Items.IRON_INGOT,
            Items.REDSTONE, Items.PISTON);
        Map<Item, Integer> before = count(world, fixture, watched);
        require(before.equals(Map.of(Items.OAK_LOG, 1, Items.COBBLESTONE, 4, Items.IRON_INGOT, 1, Items.REDSTONE, 1)),
            "fixture holds the materials: " + before);
        CraftOrder order = fixture.who().craftOrder();
        require(order.start(null, "", Items.PISTON, 1), "piston order accepted");
        return new Step() {
            @Override
            public boolean passed(ServerLevel level) {
                if (order.active()) {
                    return false;
                }

                Map<Item, Integer> after = count(level, fixture, watched);
                require(after.equals(Map.of(Items.PISTON, 1, Items.OAK_PLANKS, 1)),
                    "one piston and the spare plank, nothing duped or lost: " + after);
                require(countIn(chest(level, fixture), Items.PISTON) == 1, "the piston is in the home chest");
                remove(level, fixture);
                return true;
            }

            @Override
            public String state(ServerLevel level) {
                return describe(order) + ", " + count(level, fixture, watched);
            }
        };
    }

    /** The cobblestone is already in his block slot when the order starts: he must use it, not wait for more. */
    private static Step pistonFromBlockSlot(ServerLevel world) {
        Fixture fixture = fixture(world, false);
        Container chest = chest(world, fixture);
        fixture.who().bag().setItem(0, new ItemStack(Items.REDSTONE));
        fixture.who().bag().setItem(BoryaSack.BLOCK_1, new ItemStack(Items.COBBLESTONE, 8));
        chest.setItem(0, new ItemStack(Items.OAK_LOG));
        chest.setItem(1, new ItemStack(Items.IRON_INGOT));
        Set<Item> watched = Set.of(Items.OAK_LOG, Items.OAK_PLANKS, Items.STICK, Items.COBBLESTONE, Items.IRON_INGOT,
            Items.REDSTONE, Items.PISTON);
        Map<Item, Integer> before = count(world, fixture, watched);
        require(before.equals(Map.of(Items.OAK_LOG, 1, Items.COBBLESTONE, 8, Items.IRON_INGOT, 1, Items.REDSTONE, 1)),
            "fixture holds the materials: " + before);
        CraftOrder order = fixture.who().craftOrder();
        require(order.start(null, "", Items.PISTON, 1), "piston order accepted");
        return new Step() {
            @Override
            public boolean passed(ServerLevel level) {
                require(!order.waiting() || order.waitFor() != Items.COBBLESTONE, "waits for cobblestone he carries");
                if (order.active()) {
                    return false;
                }

                Map<Item, Integer> after = count(level, fixture, watched);
                require(after.equals(Map.of(Items.PISTON, 1, Items.OAK_PLANKS, 1, Items.COBBLESTONE, 4)),
                    "one piston, the spare plank and the other four cobblestone: " + after);
                require(countIn(chest(level, fixture), Items.PISTON) == 1, "the piston is in the home chest");
                remove(level, fixture);
                return true;
            }

            @Override
            public String state(ServerLevel level) {
                return describe(order) + ", " + count(level, fixture, watched);
            }
        };
    }

    // ---- save / load ----

    private static Step prepare(ServerLevel world) {
        roundTrip();
        Fixture fixture = fixture(world, true);
        Container chest = chest(world, fixture);
        chest.setItem(0, new ItemStack(Items.RAW_IRON, 2));
        chest.setItem(1, new ItemStack(Items.COAL));
        CraftOrder order = fixture.who().craftOrder();
        require(order.start(null, "", Items.IRON_INGOT, 2), "ingot order accepted");
        return new Step() {
            @Override
            public boolean passed(ServerLevel level) {
                Container furnace = (Container) level.getBlockEntity(fixture.furnace());
                // Mid-order: the raw iron is in the furnace, nothing is out yet.
                return order.active() && fixture.furnace().equals(order.furnace()) && furnace != null
                    && countIn(furnace, Items.RAW_IRON) > 0 && order.made() == 0;
            }

            @Override
            public String state(ServerLevel level) {
                return describe(order);
            }
        };
    }

    private static Step verify(ServerLevel world) {
        Fixture fixture = loaded(world);
        CraftOrder order = fixture.who().craftOrder();
        require(order.active() && order.item() == Items.IRON_INGOT && order.count() == 2 && order.made() < 2,
            "the order survived the restart: " + describe(order));
        require(fixture.furnace().equals(order.furnace()) && order.furnaceItem() == Items.IRON_INGOT,
            "the order still knows its furnace: " + order.furnace());
        Set<Item> watched = Set.of(Items.RAW_IRON, Items.IRON_INGOT, Items.COAL);
        return new Step() {
            @Override
            public boolean passed(ServerLevel level) {
                if (order.active()) {
                    return false;
                }

                Map<Item, Integer> after = count(level, fixture, watched);
                require(after.equals(Map.of(Items.IRON_INGOT, 2)), "two ingots, no raw iron or coal left: " + after);
                require(countIn(chest(level, fixture), Items.IRON_INGOT) == 2, "the ingots are in the home chest");
                Container furnace = (Container) level.getBlockEntity(fixture.furnace());
                require(furnace != null && furnace.isEmpty(), "nothing left in the furnace");
                remove(level, fixture);
                return true;
            }

            @Override
            public String state(ServerLevel level) {
                return describe(order) + ", " + count(level, fixture, watched);
            }
        };
    }

    /** What the entity saves mid-order comes back; an item that no longer exists drops the order. */
    private static void roundTrip() {
        UUID asker = UUID.fromString("00000000-0000-0000-0000-000000000289");
        BlockPos furnace = new BlockPos(1, 2, 3);
        CraftOrder saved = new CraftOrder();
        require(saved.start(asker, "Probe", Items.IRON_INGOT, 3), "round-trip order accepted");
        saved.made(1);
        saved.delivered(1);
        saved.furnace(furnace, Items.IRON_INGOT, 2, 1);
        saved.sub(CraftOrder.SUB_MINE);
        saved.waitFor(Items.RAW_IRON, 2);
        CompoundTag tag = new CompoundTag();
        saved.save(tag);
        CraftOrder loaded = new CraftOrder();
        loaded.load(tag);
        require(loaded.active() && loaded.item() == Items.IRON_INGOT && loaded.count() == 3 && loaded.made() == 1
                && loaded.delivered() == 1 && asker.equals(loaded.askedBy()) && "Probe".equals(loaded.askedName()),
            "order fields survive NBT: " + describe(loaded));
        require(furnace.equals(loaded.furnace()) && loaded.furnaceItem() == Items.IRON_INGOT && loaded.furnaceCount() == 2,
            "furnace survives NBT");
        require(CraftOrder.SUB_MINE.equals(loaded.sub()) && loaded.waiting() && loaded.waitFor() == Items.RAW_IRON
            && loaded.waitCount() == 2, "sub-order and wait survive NBT");
        tag.getCompound(CraftOrder.SAVED).putString("Item", NAMESPACE + ":no_such_item");
        CraftOrder gone = new CraftOrder();
        gone.load(tag);
        require(!gone.active() && gone.furnace() == null, "an unknown item clears the order");

        OrderQueue queue = new OrderQueue();
        require(queue.add(OrderState.CRAFT, Items.PISTON, 2, asker, "Probe", furnace)
            && queue.add(OrderState.MINE, Items.COBBLESTONE, 16, asker, "Probe", furnace), "queue entries accepted");
        CompoundTag queued = new CompoundTag();
        queue.save(queued);
        OrderQueue back = new OrderQueue();
        back.load(queued);
        require(back.entries().size() == 2 && back.entries().get(0).item().equals("minecraft:piston")
            && back.entries().get(0).count() == 2 && back.entries().get(1).kind().equals(OrderState.MINE)
            && furnace.equals(back.entries().get(1).center()), "queue survives NBT: " + back.entries());
    }

    // ---- fixture ----

    /** Borya at home on the flat ground of a forced chunk; a chest east, a crafting table west, a furnace south. */
    private record Fixture(BoryaEntity who, BlockPos center, BlockPos chest, BlockPos table, BlockPos furnace) {
    }

    private interface Step {
        /** True when the scenario passed; throws when it failed. */
        boolean passed(ServerLevel world);

        String state(ServerLevel world);
    }

    private record Watch(String name, long deadline, Step step) {
    }

    private static Fixture fixture(ServerLevel world, boolean withFurnace) {
        forceChunks(world);
        for (BoryaEntity old : world.getEntities(ModEntities.BORYA, who -> ((Entity) who).getTags().contains(TAG))) {
            ((Entity) old).discard();
        }

        // Day, dry and no day cycle: no sleep, no hiding from rain.
        world.setDayTime(6000L);
        world.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, world.getServer());
        world.setWeatherParameters(24000, 0, false, false);
        BlockPos center = world.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, new BlockPos(FIXTURE_X, 0, FIXTURE_Z));
        BlockPos chest = center.east(2);
        BlockPos table = center.west(2);
        BlockPos furnace = center.south(2);
        world.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        world.setBlockAndUpdate(table, Blocks.CRAFTING_TABLE.defaultBlockState());
        world.setBlockAndUpdate(furnace, withFurnace ? Blocks.FURNACE.defaultBlockState() : Blocks.AIR.defaultBlockState());

        BoryaEntity who = ModEntities.BORYA.create(world);
        require(who != null, "Borya created");
        Entity body = who;
        body.moveTo(center.getX() + 0.5, center.getY(), center.getZ() + 0.5, 0.0F, 0.0F);
        body.addTag(TAG);
        for (String name : List.of(Meters.SATIETY, Meters.ENERGY)) {
            Meter meter = who.meters().get(name);
            if (meter != null) meter.set(meter.max());
        }

        float west = center.getX() - HOME_RADIUS;
        float east = center.getX() + HOME_RADIUS + 1;
        float north = center.getZ() - HOME_RADIUS;
        float south = center.getZ() + HOME_RADIUS + 1;
        HomeMemory.Home home = new HomeMemory.Home(center.getX() + 0.5, center.getZ() + 0.5, center.getY(), center.getY() + 4,
            new float[]{west, east, east, west}, new float[]{north, north, south, south}, HomeGuess.Tier.HOME, 1.0, true,
            world.getGameTime(), null);
        who.home().assignManually(who, home, world.getGameTime());
        require(world.addFreshEntity(body), "Borya placed");
        return new Fixture(who, center, chest, table, furnace);
    }

    /**
     * The fixture after a restart: the same blocks, Borya found by his tag. The chunks are forced again: without a
     * player the saved forced chunks alone did not keep the furnace ticking after the restart (local run).
     */
    private static Fixture loaded(ServerLevel world) {
        forceChunks(world);
        List<? extends BoryaEntity> found = world.getEntities(ModEntities.BORYA, who -> ((Entity) who).getTags().contains(TAG));
        require(found.size() == 1, "one test Borya after the restart, found " + found.size());
        BlockPos center = world.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, new BlockPos(FIXTURE_X, 0, FIXTURE_Z));
        return new Fixture(found.get(0), center, center.east(2), center.west(2), center.south(2));
    }

    private static void forceChunks(ServerLevel world) {
        ChunkPos middle = new ChunkPos(new BlockPos(FIXTURE_X, 0, FIXTURE_Z));
        for (int x = middle.x - 2; x <= middle.x + 2; x++) {
            for (int z = middle.z - 2; z <= middle.z + 2; z++) {
                world.setChunkForced(x, z, true);
            }
        }
    }

    private static void remove(ServerLevel world, Fixture fixture) {
        ((Entity) fixture.who()).discard();
        for (BlockPos where : List.of(fixture.chest(), fixture.furnace())) {
            if (world.getBlockEntity(where) instanceof Container box) box.clearContent();
            world.setBlockAndUpdate(where, Blocks.AIR.defaultBlockState());
        }

        world.setBlockAndUpdate(fixture.table(), Blocks.AIR.defaultBlockState());
    }

    private static Container chest(ServerLevel world, Fixture fixture) {
        if (!(world.getBlockEntity(fixture.chest()) instanceof Container box)) {
            throw new IllegalStateException("home chest is missing");
        }

        return box;
    }

    // ---- counting ----

    /** The watched items in the bag, his hands and armour, the chest and furnace, and on the ground around home. */
    private static Map<Item, Integer> count(ServerLevel world, Fixture fixture, Set<Item> watched) {
        Map<Item, Integer> total = new LinkedHashMap<>();
        Container bag = fixture.who().bag();
        for (int slot = 0; slot < bag.getContainerSize(); slot++) {
            add(total, bag.getItem(slot), watched);
        }

        LivingEntity body = fixture.who();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            add(total, body.getItemBySlot(slot), watched);
        }

        for (BlockPos where : List.of(fixture.chest(), fixture.furnace())) {
            if (world.getBlockEntity(where) instanceof Container box) {
                for (int slot = 0; slot < box.getContainerSize(); slot++) {
                    add(total, box.getItem(slot), watched);
                }
            }
        }

        for (ItemEntity dropped : world.getEntitiesOfClass(ItemEntity.class, new AABB(fixture.center()).inflate(24.0))) {
            add(total, dropped.getItem(), watched);
        }

        return total;
    }

    private static void add(Map<Item, Integer> total, ItemStack stack, Set<Item> watched) {
        if (!stack.isEmpty() && watched.contains(stack.getItem())) {
            total.merge(stack.getItem(), stack.getCount(), Integer::sum);
        }
    }

    private static int countIn(Container box, Item item) {
        int total = 0;
        for (int slot = 0; slot < box.getContainerSize(); slot++) {
            ItemStack stack = box.getItem(slot);
            if (stack.is(item)) total += stack.getCount();
        }

        return total;
    }

    private static boolean hasWay(Map<Item, List<CraftPlanner.Way>> ways, Item item, String recipe) {
        ResourceLocation id = new ResourceLocation(NAMESPACE, recipe);
        return ways.getOrDefault(item, List.of()).stream().anyMatch(way -> way.id().equals(id));
    }

    private static String describe(CraftOrder order) {
        return order.itemId() + " " + order.made() + "/" + order.count() + " delivered " + order.delivered() + ", phase «"
            + order.phase() + "», wait " + order.waitFor() + ", furnace " + order.furnace() + ", sub «" + order.sub() + "»";
    }

    private static void require(boolean condition, String stage) {
        if (!condition) throw new IllegalStateException(stage);
    }
}
