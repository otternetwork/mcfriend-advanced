package net.donila.friend.home;

import java.util.HashSet;
import java.util.Set;
import net.donila.friend.McFriend;
import net.donila.friend.diary.Diary;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.perception.Weather;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.Remark;
import net.donila.friend.task.Colonies;
import net.donila.friend.task.NothingToDo;
import net.donila.friend.task.OtherWorld;
import net.donila.friend.task.Sights;
import net.donila.friend.task.Sleep;
import net.donila.friend.task.Task;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Plane;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.village.poi.PoiManager.Occupancy;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.item.BedItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biome.Precipitation;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gameevent.GameEvent.Context;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class BoryaBed {
    public static final String MY = "моя кровать";
    /**
     * Comforts sleeping bags and hammocks extend BedBlock but are a player's camp bed: Borya may lie in one a player
     * put down for him (the mine sleep), it is never his own bed. They are not in the vanilla HOME POI either.
     */
    public static final TagKey<Block> CAMP_BEDS = TagKey.create(Registries.BLOCK, McFriend.id("camp_beds"));
    public static final String OCCUPIED = "ты лёг в мою кровать";
    public static final String BROKE = "сломали мою кровать";
    private static final Object WHERE_WAS = new Object();
    private static final Object NEW = new Object();
    public static final String TRANSFER = "перенёс кровать";
    public static final String WET = "сплю под дождём";
    public static final int TRANSFER2 = 2;
    private static final int NEARBY = 4;
    private static final int SEARCH = 48;
    private BlockPos where;
    private boolean assigned;
    private BlockPos unreachable;
    private long unreachableTo = -1L;
    // Неудачный поход к кровати запрещает её ненадолго, а не до утра: иначе одна сбитая дорога держала ночь
    // (NightSkip писал «Боря не нашёл кровать», и игроки не могли проспать ночь).
    public static final long UNREACHABLE_RETRY = 600L;
    private Block carry;
    private BlockPos takeFromHere;
    private BlockPos carryIn;
    private Direction carryLook;
    private double pastTookOff = -1.0;
    private double pastSetDown = -1.0;
    private BlockPos yields2;
    private long yieldsTo = -1L;
    private double pastGrumbling = -1.0;
    private int cracks = -1;
    private int transfer;
    private long nightsTransfer = -1L;
    // Кровать под дождём, которую этой ночью под навес уже не унести: не снимается или навеса нет. В ней он спит и мокрым.
    private BlockPos leftWet;
    private long nightsLeftWet = -1L;
    static final double SAW_PLACE = 16.0;
    private long wholeSaw = -1L;
    static final int ON_PREP_EYE = 40;
    static final double CLOSE = 2.5;
    private boolean newSay;
    private long newWith;
    private static final long NEW_REMEMBERS = 6000L;
    private static final double NEW_NEAREST = 6.0;
    private static final double NEW_YOU_NEAREST = 16.0;
    private BlockPos replacement;
    private long nightsReplacement = -1L;
    private long nightsGrumbling = -1L;
    // Кровать, из которой Боря прогнал жителя: её место (POI HOME) держится занятым до утра, иначе житель тут же брал его снова.
    private BlockPos kept;
    private long nightsKept = -1L;

    public BlockPos where() {
        return this.where;
    }

    /** Житель прогнан из кровати bed: его место в ней не освобождается, а остаётся за Борей до утра. */
    public void keeps(ServerLevel world3, BlockPos bed) {
        if (!bed.equals(this.kept)) {
            this.lets(world3);
        }

        this.kept = bed.immutable();
        this.nightsKept = world3.getDayTime() / 24000L;
    }

    private void lets(ServerLevel world3) {
        if (this.kept != null && world3.getPoiManager().exists(this.kept, type -> type.is(PoiTypes.HOME))) {
            world3.getPoiManager().release(this.kept);
            McFriend.LOGGER.info("Боря: утро — место в кровати {} снова свободно для жителей", this.kept.toShortString());
        }

        this.kept = null;
        this.nightsKept = -1L;
    }

    public void yields2(BlockPos where, long to) {
        this.yields2 = where == null ? null : where.immutable();
        this.yieldsTo = to;
    }

    public boolean yields22(BlockPos where, long now2) {
        return this.yields2 != null && this.yields2.equals(where) && now2 < this.yieldsTo;
    }

    public double pastTookOff() {
        return this.pastTookOff;
    }

    public double pastSetDown() {
        return this.pastSetDown;
    }

    public void pastTookOff(double degrees) {
        this.pastTookOff = degrees;
    }

    public void pastSetDown(double degrees) {
        this.pastSetDown = degrees;
    }

    public double pastGrumbling() {
        return this.pastGrumbling;
    }

    public void pastGrumbling(double degrees) {
        this.pastGrumbling = degrees;
    }

    public int cracks() {
        return this.cracks;
    }

    public void cracks(int stage) {
        this.cracks = stage;
    }

    public void unreachable(BlockPos bed, ServerLevel world3) {
        this.unreachable = bed.immutable();
        this.unreachableTo = world3.getGameTime() + UNREACHABLE_RETRY;
    }

    public boolean reachable(BlockPos bed, ServerLevel world3) {
        return !bed.equals(this.unreachable) || world3.getGameTime() >= this.unreachableTo;
    }

    public boolean assigned() {
        return this.assigned;
    }

    public void assigned2(BoryaEntity who, BlockPos headboard) {
        this.where = headboard.immutable();
        this.assigned = true;
        this.unreachable = null;
        this.unreachableTo = -1L;
        this.leftWet = null;
        Sleep sleep = who.tasks().find(Sleep.class);
        if (sleep != null) {
            sleep.forgetFailure(this.where);
        }

        this.newSay = false;
        McFriend.LOGGER.info("Боря: моя кровать — {} (назначили)", this.where.toShortString());
        written2(who, "моя кровать", "назначили");
    }

    public void check(BoryaEntity who) {
        if (who.level() instanceof ServerLevel world3 && this.carry == null) {
            Set<BlockPos> player = bedPlayer(world3);
            HomeMemory.Home home = who.home().home();
            if (this.where != null) {
                if (!this.assigned && (home == null || !inHome(home, this.where))) {
                    this.lost(who, null, "она не в главном доме");
                } else if (!headboard(world3, this.where)) {
                    if (noticedWillVanish(who, this.where, this.wholeSaw)) {
                        this.lost(who, "сломали мою кровать", "сломали");
                    }
                } else if (campBed(world3.getBlockState(this.where))) {
                    this.lost(who, null, "спальник или гамак - не моя кровать");
                } else if (!this.assigned && bedInHome(world3, home) < 2) {
                    this.lost(who, null, "кровать в доме одна — твоя");
                }
            }

            if (this.where == null && home != null) {
                BlockPos newName = choice(world3, home, player);
                if (newName != null) {
                    this.where = newName;
                    this.assigned = false;
                    this.newSay = true;
                    this.newWith = world3.getGameTime();
                    McFriend.LOGGER.info("Боря: моя кровать — {} (твоя вторая в доме)", newName.toShortString());
                    written2(who, "моя кровать", "вторая в доме");
                }
            }
        }
    }

    public static boolean noticedWillVanish(BoryaEntity who, BlockPos where, long wholeSaw) {
        double far = who.getEyePosition().distanceTo(Vec3.atCenterOf(where));
        return far <= 2.5 ? true : wholeSaw >= 0L && who.level().getGameTime() - wholeSaw <= 40L && sawPlace(who, where);
    }

    public void look(BoryaEntity who) {
        // Кровати только в обычном мире (Sleep.timeToSleep): из ада место не отпускается, подождёт возвращения.
        if (this.kept != null && who.level() instanceof ServerLevel world && OtherWorld.top(world)
            && world.getDayTime() / 24000L != this.nightsKept) {
            this.lets(world);
        }

        if (who.level() instanceof ServerLevel world3 && this.where != null && this.carry == null) {
            if (headboard(world3, this.where)) {
                if (sawPlace(who, this.where)) {
                    this.wholeSaw = world3.getGameTime();
                }
            } else {
                if (noticedWillVanish(who, this.where, this.wholeSaw)) {
                    this.lost(who, "сломали мою кровать", "сломали");
                }
            }
        }
    }

    public static boolean sawPlace(BoryaEntity who, BlockPos where) {
        Vec3 middle = Vec3.atCenterOf(where);
        double far = who.getEyePosition().distanceTo(middle);
        return far <= 2.5 ? true : far <= 16.0 && Sights.beforeEye(who, middle) && Sights.sawInCell(who, where);
    }

    public void noOnPrepPlace(BoryaEntity who) {
        if (this.where != null && who.level() instanceof ServerLevel world3 && !headboard(world3, this.where)) {
            this.lost(who, "сломали мою кровать", "сломали — пришёл, а её нет");
        }
    }

    private void lost(BoryaEntity who, String event, String whySo) {
        sayLost(who, event, whySo, this.where);
        this.where = null;
        this.assigned = false;
        this.newSay = false;
    }

    private static void sayLost(BoryaEntity who, String event, String whySo, BlockPos was) {
        McFriend.LOGGER.info("Боря: кровать {} больше не моя — {}", was.toShortString(), whySo);
        if (event != null) {
            written2(who, event, whySo);
        }

        if ("сломали мою кровать".equals(event) && !who.isSleeping() && Remark.say2(who, Lines.BED_BROKE, WHERE_WAS)) {
            who.lookForNowSay(new Vec3(was.getX() + 0.5, was.getY() + 0.3, was.getZ() + 0.5), WHERE_WAS);
        }
    }

    public void sayAboutItNew(BoryaEntity who) {
        if (this.newSay && this.where != null) {
            if (this.where.equals(who.getSleepingPos().orElse(null)) || who.level().getGameTime() - this.newWith > 6000L) {
                this.newSay = false;
            } else if (!who.isSleeping() && !who.inFaint() && !who.bubble().say()) {
                Task task2 = who.tasks().current();
                if (!who.angry()
                    && !who.fleeing()
                    && (task2 == null || task2 instanceof NothingToDo || task2 instanceof Sleep || "ходить за мной".equals(task2.name()))) {
                    if (!(this.where.distToCenterSqr(who.position()) > 36.0) && who.level().getNearestPlayer(who, 16.0) != null) {
                        if (Remark.say2(who, Lines.NEW_BED, NEW, Set.of("сам"))) {
                            this.newSay = false;
                            who.lookForNowSay(new Vec3(this.where.getX() + 0.5, this.where.getY() + 0.3, this.where.getZ() + 0.5), NEW);
                        }
                    }
                }
            }
        }
    }

    private static void written2(BoryaEntity who, String event, String how) {
        who.diary().write(who.level().getGameTime(), event, how, "кровать", 1, "кровать");
    }

    static int bedInHome(ServerLevel world3, HomeMemory.Home home) {
        Placed setDown = Placed.of(world3);
        return (int)world3.getPoiManager()
            .findAllClosestFirstWithType(
                type -> type.is(PoiTypes.HOME),
                where -> setDown.exists(where) && headboard(world3, where) && inHome(home, where),
                BlockPos.containing(home.x(), home.lower(), home.z()),
                48,
                Occupancy.ANY
            )
            .count();
    }

    public static Set<BlockPos> bedYour(ServerLevel world3, BoryaEntity who) {
        Set<BlockPos> your = new HashSet<>(bedPlayer(world3));
        HomeMemory.Home home = who.home().home();
        if (home == null) {
            return your;
        }

        BlockPos own2 = who.bed().where();
        Placed setDown = Placed.of(world3);
        world3.getPoiManager()
            .findAllClosestFirstWithType(
                type -> type.is(PoiTypes.HOME),
                where -> setDown.exists(where) && headboard(world3, where) && inHome(home, where) && !where.equals(own2),
                BlockPos.containing(home.x(), home.lower(), home.z()),
                48,
                Occupancy.ANY
            )
            .forEach(pair -> your.add((BlockPos)pair.getSecond()));
        return your;
    }

    static BlockPos choice(ServerLevel world3, HomeMemory.Home home, Set<BlockPos> player) {
        if (bedInHome(world3, home) < 2) {
            return null;
        }

        BlockPos offFrom = null;

        for (BlockPos toward : player) {
            if (inHome(home, toward)) {
                offFrom = toward;
                break;
            }
        }

        if (offFrom == null) {
            offFrom = BlockPos.containing(home.x(), home.lower(), home.z());
        }

        Placed setDown = Placed.of(world3);
        return world3.getPoiManager()
            .findAllClosestFirstWithType(
                type -> type.is(PoiTypes.HOME),
                where -> !player.contains(where) && setDown.exists(where) && headboard(world3, where) && inHome(home, where),
                offFrom,
                48,
                Occupancy.ANY
            )
            .map(pair -> (BlockPos)pair.getSecond())
            .findFirst()
            .orElse(null);
    }

    public BlockPos replacement(ServerLevel world3) {
        return world3.getDayTime() / 24000L == this.nightsReplacement ? this.replacement : null;
    }

    public void replacement(ServerLevel world3, BlockPos where) {
        this.replacement = where.immutable();
        this.nightsReplacement = world3.getDayTime() / 24000L;
    }

    public void grumbling3(BoryaEntity who, ServerLevel world3, String who2) {
        long nights = world3.getDayTime() / 24000L;
        if (nights != this.nightsGrumbling) {
            this.nightsGrumbling = nights;
            McFriend.LOGGER.info("Боря: в моей кровати {} — ворчу, лягу в другую", who2);
            written2(who, "ты лёг в мою кровать", who2);
        }
    }

    public static String whoHer(ServerLevel world3, BlockPos where) {
        for (ServerPlayer player : world3.players()) {
            if (player.isSleeping() && where.equals(player.getSleepingPos().orElse(null))) {
                return "ты";
            }
        }

        return world3.getEntitiesOfClass(LivingEntity.class, new AABB(where).inflate(1.0), e -> e.isSleeping() && where.equals(e.getSleepingPos().orElse(null)))
            .stream()
            .map(e -> e.getName().getString())
            .findFirst()
            .orElse(null);
    }

    public static Set<BlockPos> bedPlayer(ServerLevel world3) {
        Set<BlockPos> all = new HashSet<>();

        for (ServerPlayer player : world3.getServer().getPlayerList().getPlayers()) {
            if (player.getRespawnPosition() != null && player.getRespawnDimension() == world3.dimension()) {
                all.add(player.getRespawnPosition());
            }
        }

        return all;
    }

    public static boolean campBed(BlockState state) {
        return state.is(CAMP_BEDS);
    }

    public static boolean headboard(ServerLevel world3, BlockPos where) {
        BlockState s = world3.getBlockState(where);
        return s.getBlock() instanceof BedBlock && s.getValue(BedBlock.PART) == BedPart.HEAD;
    }

    public static boolean inHome(HomeMemory.Home home, BlockPos p) {
        if (p.getY() >= home.lower() - 1 && p.getY() <= home.top()) {
            float[] x = home.cornerX();
            float[] z = home.cornerZ();
            int n = x.length;
            double px = p.getX() + 0.5;
            double pz = p.getZ() + 0.5;
            if (n < 3) {
                return false;
            }

            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                if ((x[j] - x[i]) * (pz - z[i]) - (z[j] - z[i]) * (px - x[i]) < -1.0E-9) {
                    return false;
                }
            }

            return true;
        } else {
            return false;
        }
    }

    public static boolean underRain(ServerLevel world3, BlockPos head) {
        BlockState s = world3.getBlockState(head);
        if (!(s.getBlock() instanceof BedBlock)) {
            return false;
        }

        BlockPos feet = head.relative(((Direction)s.getValue(BedBlock.FACING)).getOpposite());
        return Weather.falls(world3, head.above()) == Precipitation.RAIN || Weather.falls(world3, feet.above()) == Precipitation.RAIN;
    }

    public boolean carry2() {
        return this.carry != null;
    }

    public BlockPos takeFromHere() {
        return this.takeFromHere;
    }

    public BlockPos carryIn() {
        return this.carryIn;
    }

    public Direction carryLook() {
        return this.carryLook;
    }

    public void carryIn(BlockPos head, Direction look3) {
        this.carryIn = head.immutable();
        this.carryLook = look3;
    }

    public boolean mayAgainCarry(ServerLevel world3) {
        return (world3.getDayTime() / 24000L != this.nightsTransfer || this.transfer < 2) && !this.leftWet(world3);
    }

    /** Свою кровать этой ночью он оставляет под дождём и больше не пробует её унести. */
    public void leaveWet(ServerLevel world3, BlockPos bed) {
        this.leftWet = bed.immutable();
        this.nightsLeftWet = world3.getDayTime() / 24000L;
    }

    private boolean leftWet(ServerLevel world3) {
        return this.leftWet != null && this.leftWet.equals(this.where) && world3.getDayTime() / 24000L == this.nightsLeftWet;
    }

    public void take(BoryaEntity who, ServerLevel world3, BlockPos whereTo, Direction look3) {
        if (this.where != null && headboard(world3, this.where)) {
            BlockPos head = this.where;
            BlockState s = world3.getBlockState(head);
            BlockPos feet = head.relative(((Direction)s.getValue(BedBlock.FACING)).getOpposite());
            BlockState n2 = world3.getBlockState(feet);
            long nights = world3.getDayTime() / 24000L;
            if (nights != this.nightsTransfer) {
                this.nightsTransfer = nights;
                this.transfer = 0;
            }

            this.transfer++;
            who.swing(InteractionHand.MAIN_HAND);
            // Сначала снять, потом брать в руку: блок под защитой (never_break, закрытая колония) остаётся на месте, и
            // кровать в руке была бы второй. Кровать без предмета (бывает у модов) нести нечем.
            if (s.getBlock().asItem() == Items.AIR
                || !world3.destroyBlock(head, false, who)
                || world3.getBlockState(head).getBlock() instanceof BedBlock) {
                McFriend.LOGGER.info("Боря: кровать {} не снимается, оставляю", head.toShortString());
                this.leaveWet(world3, head);
                return;
            }

            if (n2.getBlock() instanceof BedBlock) {
                world3.levelEvent(2001, feet, Block.getId(n2));
                if (world3.getBlockState(feet).getBlock() instanceof BedBlock) {
                    world3.removeBlock(feet, false);
                }
            }

            this.carry = s.getBlock();
            this.takeFromHere = head.immutable();
            this.carryIn(whereTo, look3);
            this.where = null;
            this.assigned = false;
            // Левая рука (обычно щит) - в мешок, а не затирается кроватью: несёт её долго, и ноша переживает сохранение мира.
            // Копия напоказ - не вещь, в мешок ей нельзя.
            who.hidesCopy();
            ItemStack wasLeft = who.getOffhandItem();
            if (!wasLeft.isEmpty()) {
                ItemStack rest = who.stow(wasLeft);
                if (!rest.isEmpty()) {
                    who.spawnAtLocation(rest);
                }
            }

            who.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(this.carry));
            who.setDropChance(EquipmentSlot.OFFHAND, 2.0F);
            McFriend.LOGGER.info("Боря: снял кровать {} — несу под навес в {}", head.toShortString(), whereTo.toShortString());
        }
    }

    /**
     * Places the bed he carries, using up the real item. False: not placed, and he no longer carries it - the item went
     * back into the bag (or to his feet), or there was none and the bed is lost.
     */
    public boolean placeCarried(BoryaEntity who, ServerLevel world3, BlockPos head, Direction look3, String how, String whyNot) {
        ItemStack bed = this.takeCarried(who);
        if (bed.isEmpty()) {
            return false;
        }

        if (!setDown2(world3, who, this.carry, head, look3)) {
            this.stowCarried(who, bed, whyNot);
            return false;
        }

        this.setDown(who, head, how);
        return true;
    }

    // The bed item he really has: a fight may have moved it from the hand into the bag, the player may have taken it.
    private ItemStack takeCarried(BoryaEntity who) {
        who.hidesCopy();
        ItemStack inHand = who.getOffhandItem();
        ItemStack bed = takeOne(this.carry.asItem(), inHand, who.bag());
        if (inHand.isEmpty()) {
            who.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        }

        if (bed.isEmpty()) {
            BlockPos was = this.takeFromHere == null ? who.blockPosition() : this.takeFromHere;
            this.carriesNothing();
            sayLost(who, "сломали мою кровать", "нёс, а её нет ни в руке, ни в мешке", was);
        }

        return bed;
    }

    /** Takes one such bed out of the hand, else out of the bag. Empty when there is none. */
    static ItemStack takeOne(Item bed, ItemStack inHand, Container bag) {
        if (inHand.is(bed)) {
            return inHand.split(1);
        }

        for (int slot = 0; slot < bag.getContainerSize(); slot++) {
            if (bag.getItem(slot).is(bed)) {
                return bag.removeItem(slot, 1);
            }
        }

        return ItemStack.EMPTY;
    }

    private void carriesNothing() {
        this.carry = null;
        this.takeFromHere = null;
        this.carryIn = null;
        this.carryLook = null;
    }

    private void setDown(BoryaEntity who, BlockPos head, String how) {
        this.where = head.immutable();
        this.assigned = true;
        this.carriesNothing();
        McFriend.LOGGER.info("Боря: поставил кровать {} — {}", head.toShortString(), how);
        written2(who, "перенёс кровать", how);
    }

    public void wet(BoryaEntity who, String whySo) {
        McFriend.LOGGER.info("Боря: сплю под дождём — {}", whySo);
        written2(who, "сплю под дождём", whySo);
    }

    // Returns false when the world refused either half (a protection mod, a block that appeared meanwhile). Then
    // nothing of the bed is left standing and the caller keeps the bed item.
    private static boolean setDown2(ServerLevel world3, BoryaEntity who, Block bed, BlockPos head, Direction look3) {
        BlockState s = (BlockState)bed.defaultBlockState().setValue(BedBlock.FACING, look3);
        BlockPos feet = head.relative(look3.getOpposite());
        if (Colonies.closed(world3, head) || Colonies.closed(world3, feet)) {
            return false;
        }

        BlockState foot = (BlockState)s.setValue(BedBlock.PART, BedPart.FOOT);
        if (!world3.setBlock(feet, foot, 3)) {
            return false;
        }

        if (!world3.setBlock(head, (BlockState)s.setValue(BedBlock.PART, BedPart.HEAD), 3)) {
            if (world3.getBlockState(feet) == foot) {
                world3.removeBlock(feet, false);
            }

            return false;
        }

        SoundType sound = s.getSoundType();
        world3.playSound(null, head, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);
        world3.gameEvent(GameEvent.BLOCK_PLACE, head, Context.of(who, s));
        return true;
    }

    public static Vec3 middle(BlockPos head, Direction look3) {
        return Vec3.atLowerCornerOf(head).add(0.5 - look3.getStepX() * 0.5, 0.5625, 0.5 - look3.getStepZ() * 0.5);
    }

    public static boolean nobody(ServerLevel world3, BoryaEntity who, BlockPos head, BlockPos feet) {
        AABB where = new AABB(head).minmax(new AABB(feet));
        return world3.getEntitiesOfClass(LivingEntity.class, where, e -> e != who).isEmpty();
    }

    public void placedNearby(BoryaEntity who, ServerLevel world3, String whySo) {
        if (this.carry != null) {
            BoryaBed.Place place3 = placeNearby(who, world3);
            if (place3 != null) {
                who.swing(InteractionHand.OFF_HAND);
                this.placeCarried(
                    who, world3, place3.head(), place3.look3(), "рядом с собой — " + whySo,
                    "не удалось поставить кровать рядом с собой (" + whySo + ")"
                );
            } else {
                ItemStack bed = this.takeCarried(who);
                if (!bed.isEmpty()) {
                    this.stowCarried(who, bed, "кровать поставить негде (" + whySo + ")");
                }
            }
        }
    }

    // The carried bed couldn't be placed: back into the bag, or at his feet when the bag is full.
    private void stowCarried(BoryaEntity who, ItemStack bed, String whySo) {
        ItemStack remained = who.stow(bed);
        if (remained.isEmpty()) {
            McFriend.LOGGER.info("Боря: {} — убрал в мешок, поставлю, как найду место", whySo);
        } else {
            who.spawnAtLocation(remained);
            McFriend.LOGGER.info("Боря: {}, мешок полон — бросил под ноги", whySo);
        }

        this.carriesNothing();
    }

    public boolean fromSack(BoryaEntity who, ServerLevel world3) {
        if (this.where == null && this.carry == null && !world3.isDay()) {
            int slot = -1;

            for (int i = 0; i < who.bag().getContainerSize(); i++) {
                if (who.bag().getItem(i).getItem() instanceof BedItem) {
                    slot = i;
                    break;
                }
            }

            if (slot < 0) {
                return false;
            }

            BoryaBed.Place place3 = placeNearby(who, world3);
            if (place3 == null) {
                return false;
            }

            ItemStack bed = who.bag().getItem(slot);
            Block which = ((BedItem)bed.getItem()).getBlock();
            who.swing(InteractionHand.MAIN_HAND);
            if (!setDown2(world3, who, which, place3.head(), place3.look3())) {
                // The bed stays in the bag; the next night check looks for a spot again.
                return false;
            }

            bed.shrink(1);
            who.bag().setItem(slot, bed.isEmpty() ? ItemStack.EMPTY : bed);
            this.setDown(who, place3.head(), "из мешка");
            return true;
        } else {
            return false;
        }
    }

    private static BoryaBed.Place placeNearby(BoryaEntity who, ServerLevel world3) {
        BlockPos by = who.blockPosition();
        BlockPos best = null;
        Direction bestLook3 = null;
        double better = Double.MAX_VALUE;

        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -4; dx <= 4; dx++) {
                for (int dz = -4; dz <= 4; dz++) {
                    BlockPos head = by.offset(dx, dy, dz);

                    for (Direction look3 : Plane.HORIZONTAL) {
                        BlockPos feet = head.relative(look3.getOpposite());
                        if (fits(world3, head) && fits(world3, feet) && nobody(world3, who, head, feet)) {
                            boolean dry = !underRainCell(world3, head) && !underRainCell(world3, feet);
                            double far = head.distSqr(by) - (dry ? 10000.0 : 0.0);
                            if (far < better) {
                                better = far;
                                best = head;
                                bestLook3 = look3;
                            }
                        }
                    }
                }
            }
        }

        return best == null ? null : new BoryaBed.Place(best.immutable(), bestLook3);
    }

    private static boolean fits(ServerLevel world3, BlockPos toward) {
        BlockState s = world3.getBlockState(toward);
        BlockPos under = toward.below();
        return s.getFluidState().isEmpty() && (s.isAir() || s.canBeReplaced())
            && world3.getBlockState(under).isFaceSturdy(world3, under, Direction.UP) && !Colonies.closed(world3, toward);
    }

    private static boolean underRainCell(ServerLevel world3, BlockPos toward) {
        return Weather.falls(world3, toward) == Precipitation.RAIN;
    }

    public void save(CompoundTag tag) {
        if (this.where != null || this.carry != null || this.kept != null) {
            CompoundTag toward = new CompoundTag();
            if (this.kept != null) {
                toward.putLong("держу", this.kept.asLong());
                toward.putLong("держу_сутки", this.nightsKept);
            }

            if (this.where != null) {
                toward.putLong("где", this.where.asLong());
                toward.putBoolean("назначена", this.assigned);
            }

            if (this.carry != null) {
                toward.putString("несу", BuiltInRegistries.BLOCK.getKey(this.carry).toString());
                if (this.takeFromHere != null) {
                    toward.putLong("откуда", this.takeFromHere.asLong());
                }

                if (this.carryIn != null && this.carryLook != null) {
                    toward.putLong("куда", this.carryIn.asLong());
                    toward.putInt("смотрит", this.carryLook.get2DDataValue());
                }
            }

            tag.put("Кровать", toward);
        }
    }

    public void load(CompoundTag tag) {
        if (tag.contains("Кровать")) {
            CompoundTag toward = tag.getCompound("Кровать");
            this.where = toward.contains("где") ? BlockPos.of(toward.getLong("где")) : null;
            this.assigned = toward.getBoolean("назначена");
            this.kept = toward.contains("держу") ? BlockPos.of(toward.getLong("держу")) : null;
            this.nightsKept = this.kept == null ? -1L : toward.getLong("держу_сутки");
            if (toward.contains("несу")) {
                Block which = (Block)BuiltInRegistries.BLOCK.get(ResourceLocation.parse(toward.getString("несу")));
                this.carry = which instanceof BedBlock ? which : Blocks.RED_BED;
                this.takeFromHere = toward.contains("откуда") ? BlockPos.of(toward.getLong("откуда")) : null;
                if (toward.contains("куда")) {
                    this.carryIn = BlockPos.of(toward.getLong("куда"));
                    this.carryLook = Direction.from2DDataValue(toward.getInt("смотрит"));
                }
            }
        }
    }

    static {
        Diary.category2("моя кровать", Diary.Category.IMPRESSIONS);
        Diary.category2("ты лёг в мою кровать", Diary.Category.IMPRESSIONS);
        Diary.category2("сломали мою кровать", Diary.Category.IMPRESSIONS);
        Diary.category2("перенёс кровать", Diary.Category.IMPRESSIONS);
        Diary.category2("сплю под дождём", Diary.Category.IMPRESSIONS);
    }

    private record Place(BlockPos head, Direction look3) {
    }
}
