package net.donila.friend.task;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.home.BoryaBed;
import net.donila.friend.home.HomeMemory;
import net.donila.friend.meter.Tiredness;
import net.donila.friend.module.emotecraft.BoryaGesture;
import net.donila.friend.module.emotecraft.EmotecraftModule;
import net.donila.friend.move.Terrain;
import net.donila.friend.perception.Weather;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.Remark;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.AbstractChestBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Кот у огня: вечером и в непогоду садится у горящей печки или костра дома и дремлет. Водит его {@link NothingToDo}
 * (фазы WARM_GO и WARM), здесь - какой огонь, какая клетка и что он там делает. Огонь не трогает и не зажигает.
 */
public final class WarmSpot {
    private static final double YOU_NEAR = 32.0;
    private static final double YOU_FAR = 48.0;
    private static final double YOU_HEAR = 16.0;
    private static final double FIRE_FAR = 24.0;
    private static final int YARD = 8;
    private static final int FIRES = 3;
    private static final double HUNGRY = 5.0;
    private static final int CHECK = 20;
    /** Сначала поворачивается к огню, потом садится. */
    private static final int TURNS = 15;
    private static final int SAY_AFTER = 40;
    private static final int DOZE_AFTER = 100;
    private static final float DOZE_EYELID = 60.0F;
    private static final float NAP_EYELID = 100.0F;
    private static final float SAY_CHANCE = 0.6F;
    private static final int OUT_STAYS = 60;
    private static final int WAKE_STAYS = 40;
    /** Сидя, он ниже, а взгляд считается от роста стоя: смотрит чуть выше огня. */
    private static final double LOOK_UP = 1.1;
    private static final int[][] BY_FURNACE = {{2, 1}, {2, -1}, {1, 1}, {1, -1}, {1, 2}, {1, -2}, {2, 2}, {2, -2}};
    private static final int[][] BY_CAMPFIRE = {
        {2, 0}, {-2, 0}, {0, 2}, {0, -2}, {2, 1}, {2, -1}, {-2, 1}, {-2, -1}, {1, 2}, {-1, 2}, {1, -2}, {-1, -2}
    };
    private final WarmTimes times = new WarmTimes();
    private BlockPos fire;
    private BlockPos cell;
    private boolean campfire;
    private int aliveIn;
    private Vec3 where;
    private int satFor;
    private int left;
    private int nap;
    private int toNap;
    private int rises;

    public void tick(BoryaEntity who) {
        if (who.tickCount % CHECK == 0) {
            this.times.weather(who.level().isRaining(), who.level().getGameTime());
        }
    }

    /** Идёт к огню или сидит у него. Отметку каждый тик ставит само дело: брошенное дело сидеть его не оставит. */
    public boolean active(BoryaEntity who) {
        return this.cell != null && who.tickCount - this.aliveIn <= 2;
    }

    public boolean sits(BoryaEntity who) {
        return this.active(who) && this.where != null && this.satFor >= TURNS && !this.moved(who);
    }

    /** На сколько процентов опущены веки, пока дремлет. */
    public float eyelid(BoryaEntity who) {
        if (this.rises > 0 || this.satFor < DOZE_AFTER || !this.sits(who)) {
            return 0.0F;
        }

        return this.nap > 0 ? NAP_EYELID : DOZE_EYELID;
    }

    private boolean moved(BoryaEntity who) {
        return who.position().distanceToSqr(this.where) > 0.25;
    }

    /** Клетка у огня, куда пойти сейчас, или null. */
    BlockPos find(BoryaEntity who) {
        if (!(who.level() instanceof ServerLevel world)) {
            return null;
        }

        long now = world.getGameTime();
        if (!this.times.mayGo(world.getDayTime(), now, badWeather(who)) || !free(who, world)) {
            return null;
        }

        HomeMemory.Home home = who.home().home();
        // Под дождём - только уже сухой и дома: иначе его тут же увело бы «укрыться».
        if (home == null || rain(who) && !(Shelter.home2(who) && Hide.dry(who))) {
            return null;
        }

        for (BlockPos near : fires(who, world, home)) {
            BlockPos found = place(who, world, near);
            if (found != null) {
                this.fire = near;
                this.cell = found;
                this.campfire = world.getBlockState(near).getBlock() instanceof CampfireBlock;
                this.where = null;
                this.satFor = 0;
                this.rises = 0;
                this.aliveIn = who.tickCount;
                McFriend.LOGGER
                    .info("Боря: иду греться - огонь {}, клетка {}", near.toShortString(), found.toShortString());
                return found;
            }
        }

        this.times.nothing(now);
        return null;
    }

    private static boolean badWeather(BoryaEntity who) {
        return who.weather().now2().what() != Weather.Precipitation.CLEARLY;
    }

    private static boolean rain(BoryaEntity who) {
        Weather.Precipitation what = who.weather().now2().what();
        return what == Weather.Precipitation.RAIN || what == Weather.Precipitation.STORM;
    }

    private static boolean free(BoryaEntity who, ServerLevel world) {
        return OtherWorld.top(world)
            && !who.switched("ходить за мной")
            && !who.inPathHome()
            && !who.mine().locked()
            && !who.ownMine().inTrip()
            && !who.homeRepair().offerOpen()
            && !Colonies.hasOrder(who)
            && !who.water().occupied(who)
            && !Tiredness.tired(who)
            && calm(who)
            && HouseholdChests.playerNearby(who, YOU_NEAR) != null;
    }

    private static boolean calm(BoryaEntity who) {
        return !who.ordered()
            && !who.angry()
            && !who.enemy().alert()
            && !who.isInWater()
            && who.hurtTime == 0
            && who.meters().value("сытость") >= HUNGRY;
    }

    // Огонь - блок-сущность: берёт их списки у загруженных кусков вокруг дома, блоки не перебирает.
    private static List<BlockPos> fires(BoryaEntity who, ServerLevel world, HomeMemory.Home home) {
        double minX = home.x();
        double maxX = home.x();
        double minZ = home.z();
        double maxZ = home.z();
        for (int i = 0; i < home.cornerX().length; i++) {
            minX = Math.min(minX, home.cornerX()[i]);
            maxX = Math.max(maxX, home.cornerX()[i]);
            minZ = Math.min(minZ, home.cornerZ()[i]);
            maxZ = Math.max(maxZ, home.cornerZ()[i]);
        }

        AABB yard = new AABB(minX - YARD, home.lower() - 4, minZ - YARD, maxX + YARD, home.top() + 4, maxZ + YARD);
        boolean dry = !badWeather(who);
        List<BlockPos> found = new ArrayList<>();
        for (int cx = section(yard.minX); cx <= section(yard.maxX); cx++) {
            for (int cz = section(yard.minZ); cz <= section(yard.maxZ); cz++) {
                LevelChunk chunk = world.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) {
                    continue;
                }

                for (BlockPos p : chunk.getBlockEntities().keySet()) {
                    BlockState state = chunk.getBlockState(p);
                    boolean campfire = state.getBlock() instanceof CampfireBlock;
                    if ((campfire || AnyFurnace.block(state))
                        && lit(state)
                        && p.distToCenterSqr(who.position()) <= FIRE_FAR * FIRE_FAR
                        // Костёр во дворе - только в сухую погоду.
                        && (BoryaBed.inHome(home, p) ? dry || Shelter.dry(world, p)
                            : campfire && dry && yard.contains(Vec3.atCenterOf(p)))) {
                        found.add(p.immutable());
                    }
                }
            }
        }

        found.sort(Comparator.comparingDouble(p -> p.distToCenterSqr(who.position())));
        return found.size() > FIRES ? found.subList(0, FIRES) : found;
    }

    private static int section(double at) {
        return SectionPos.blockToSectionCoord((int)Math.floor(at));
    }

    private static boolean lit(BlockState state) {
        return state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT);
    }

    // У печки - наискосок от её лица: две клетки прямо перед ней остаются игроку.
    // У костра - в двух блоках с любой стороны.
    private static BlockPos place(BoryaEntity who, ServerLevel world, BlockPos fire) {
        BlockState state = world.getBlockState(fire);
        boolean front = !(state.getBlock() instanceof CampfireBlock)
            && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING);
        Direction ahead = front ? state.getValue(BlockStateProperties.HORIZONTAL_FACING) : Direction.NORTH;
        for (int[] step : front ? BY_FURNACE : BY_CAMPFIRE) {
            BlockPos aside = fire.relative(ahead, step[0]).relative(ahead.getClockWise(), step[1]);
            for (BlockPos p : List.of(aside, aside.below(), aside.above())) {
                if (suits(who, world, p, fire)) {
                    return p;
                }
            }
        }

        return null;
    }

    private static boolean suits(BoryaEntity who, ServerLevel world, BlockPos p, BlockPos fire) {
        if (!world.isLoaded(p)
            || !Terrain.standable(world, p, who.getBbHeight())
            || Terrain.painStands(world, p)
            || Colonies.closed(who, p)
            || world.isRaining() && !Shelter.dry(world, p)
            || !who.mine().mayThereTo(who, p)
            || !world.getEntitiesOfClass(LivingEntity.class, new AABB(p), other -> other != who).isEmpty()
            || passage(world.getBlockState(p))) {
            return false;
        }

        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockState near = world.getBlockState(p.relative(side));
            boolean chest = near.getBlock() instanceof AbstractChestBlock
                && near.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                && near.getValue(BlockStateProperties.HORIZONTAL_FACING) == side.getOpposite();
            if (chest || passage(near) || near.getBlock() instanceof BedBlock) {
                return false;
            }
        }

        Vec3 head = Vec3.atBottomCenterOf(p).add(0.0, 0.9, 0.0);
        BlockHitResult hit = world.clip(
            new ClipContext(head, Vec3.atCenterOf(fire), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, who)
        );
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(fire);
    }

    private static boolean passage(BlockState state) {
        return state.getBlock() instanceof DoorBlock || state.getBlock() instanceof FenceGateBlock;
    }

    /** Ещё идёт к огню: зовёт каждый тик по дороге. false - идти уже незачем. */
    boolean goesOn(BoryaEntity who) {
        if (!this.stays(who) || who.tickCount % CHECK == 0 && !this.burns(who)) {
            return false;
        }

        this.aliveIn = who.tickCount;
        return true;
    }

    private boolean burns(BoryaEntity who) {
        return lit(who.level().getBlockState(this.fire));
    }

    private boolean stays(BoryaEntity who) {
        if (this.cell == null || !calm(who) || who.switched("ходить за мной")) {
            return false;
        }

        return who.tickCount % CHECK != 0
            || HouseholdChests.playerNearby(who, YOU_FAR) != null
                && !(who.level() instanceof ServerLevel world && world.isRaining() && !Shelter.dry(world, this.cell));
    }

    void sitDown(BoryaEntity who) {
        long now = who.level().getGameTime();
        boolean bad = badWeather(who);
        this.times.sat(who.level().getDayTime(), now, bad);
        this.where = who.position();
        this.satFor = 0;
        this.left = bad ? between(who, 2400, 4800) : between(who, 1800, 2400);
        this.nap = 0;
        this.toNap = between(who, 200, 400);
        McFriend.LOGGER.info("Боря: сел у огня на {} с", this.left / 20);
    }

    /** Сидит: зовёт каждый тик. whose - дело, от чьего имени говорит. false - посидел, пора вставать. */
    boolean warms(BoryaEntity who, Object whose) {
        if (!this.stays(who) || this.moved(who)) {
            return false;
        }

        this.aliveIn = who.tickCount;
        this.satFor++;
        if (!who.aboutRain().holdGaze()) {
            Gaze.eye3(who, Vec3.atBottomCenterOf(this.fire).add(0.0, LOOK_UP, 0.0));
        }

        if (this.rises > 0) {
            return --this.rises > 0;
        }

        if (who.tickCount % CHECK == 0 && !this.burns(who)) {
            McFriend.LOGGER.info("Боря: огонь погас - встаю");
            this.say(who, Lines.WARM_OUT, whose, 1.0F);
            this.rises = OUT_STAYS;
        } else if (--this.left <= 0) {
            this.say(who, Lines.WARM_WAKE, whose, SAY_CHANCE);
            EmotecraftModule.play(who, BoryaGesture.STRETCH);
            this.rises = WAKE_STAYS;
        } else if (this.satFor == SAY_AFTER) {
            this.say(who, this.campfire ? Lines.WARM_CAMPFIRE : Lines.WARM_FURNACE, whose, SAY_CHANCE);
        } else if (this.nap > 0) {
            this.nap--;
        } else if (--this.toNap <= 0) {
            this.nap = between(who, 60, 100);
            this.toNap = between(who, 200, 400);
        }

        return true;
    }

    private void say(BoryaEntity who, ResourceLocation kind, Object whose, float chance) {
        boolean heard = !who.bubble().say() && HouseholdChests.playerNearby(who, YOU_HEAR) != null;
        if (heard && who.getRandom().nextFloat() < chance) {
            Remark.say2(who, kind, whose);
        }
    }

    /** Кончилось чем угодно. Так и не сел - это неудача, сидел - вечер или непогода уже потрачены. */
    void over(BoryaEntity who) {
        if (this.cell != null && this.where == null) {
            this.times.failed(who.level().getDayTime(), who.level().getGameTime(), badWeather(who));
        }

        this.cell = null;
        this.fire = null;
        this.where = null;
        this.rises = 0;
    }

    private static int between(BoryaEntity who, int least, int most) {
        return least + who.getRandom().nextInt(most - least + 1);
    }
}
