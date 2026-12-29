package net.donila.friend.task;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.ModEntities;
import net.donila.friend.move.Terrain;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.Remark;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A trip to the Nether with a player (after MrGlany/myfriend-Borya-reborn task/NetherJourney and NetherRemarks).
 *
 * <p>A player he follows by the "follow me" button walks through a Nether portal near him: instead of going home he
 * walks into the same portal ({@link IntoPortal}). That is his own move, like the move home from another world:
 * {@link BoryaEntity#canChangeDimensions} (in 1.21.1 {@link BoryaEntity#canUsePortal} too) is true only while he goes
 * after the player, and only into the world the player went to. In the Nether his AI runs only following, fighting,
 * eating and talking; home, bed, mine, storage and farm work wait for the overworld. He comes back the same way,
 * through a portal after a player. When no living player is with him in the Nether (died, logged off, left some other
 * way), he goes home by the usual rescue ({@code notInOwnWorld}). The End, Twilight Forest and other worlds stay as
 * before.
 */
public final class NetherTrip {
    // A player counts as gone through a portal next to him if he stood in it at most this long before the move.
    static final long SEEN_FRESH = 60L;
    // He goes after a player who was at most this far from him.
    static final double FOLLOW_FAR = 48.0;
    // Time to reach the portal. In the overworld OtherWorld.hold keeps his chunks ticking; in an empty Nether
    // entities stop ticking after 300 ticks (emptyTime in ServerLevel.tick), so the way back must be shorter.
    static final long CROSS_FROM_TOP = 600L;
    static final long CROSS_FROM_NETHER = 240L;
    // In the Nether a living player must be this close; nobody for this many ticks, and he goes home.
    static final double WITH_YOU = 128.0;
    static final int ALONE = 100;
    // The line about the new world: this long after the arrival, and only within a minute.
    static final int SAY_AFTER = 40;
    static final int SAY_UNTIL = 1200;
    // In the Nether he catches up by the usual "no road" move when Follow found no road or he is this far.
    static final double FAR_BEHIND = 48.0;
    static final int FAR_BEHIND_TICKS = 200;
    private boolean there;
    private boolean arrived;
    private Crossing crossing;
    private final Map<UUID, Seen> seen = new HashMap<>();
    private int alone;
    private int sayIn = -1;
    private int lookIn;
    private int farBehind;

    record Crossing(ResourceKey<Level> from, ResourceKey<Level> into, BlockPos portal, UUID player, long until) {
    }

    private record Seen(BlockPos portal, long when, double far) {
    }

    static boolean pair(Level from, Level to) {
        return from.dimension() == Level.OVERWORLD && to.dimension() == Level.NETHER
            || from.dimension() == Level.NETHER && to.dimension() == Level.OVERWORLD;
    }

    /** He is in the Nether on a trip with a player: his AI runs there and he is not sent home. */
    public boolean there(BoryaEntity who) {
        return this.there && who.level().dimension() == Level.NETHER;
    }

    Crossing crossing() {
        return this.crossing;
    }

    /** He is on his way into a portal after a player: portals may take him. */
    public boolean portalOpen(BoryaEntity who) {
        return this.crossing != null && who.level().dimension() == this.crossing.from() && who.isAlive() && !who.isPassenger();
    }

    /** A portal may take him into this world now. */
    public boolean opens(BoryaEntity who, ResourceKey<Level> where) {
        return this.portalOpen(who) && where == this.crossing.into();
    }

    /** Tasks his AI runs in the Nether; everything else waits for the overworld. */
    static boolean allows(BoryaEntity who, Task task) {
        return OtherWorld.top(who.level())
            || task instanceof IntoPortal
            || task instanceof Fallen
            || task instanceof Faint
            || task instanceof GoesOut
            || task instanceof Fight
            || task instanceof Foe
            || task instanceof Boom
            || task instanceof Ashore
            || task instanceof Fear
            || task instanceof Eat
            || task instanceof AsksForPiece
            || task instanceof Follow
            || task instanceof Pickup
            || task instanceof Received
            || task instanceof ForGift
            || task instanceof HoldsValuable
            || task instanceof BringBack
            || task instanceof Tool
            || task instanceof GivesWay
            || task instanceof Grumble
            || task instanceof Tell
            || task instanceof NothingToDo;
    }

    /** A player changed worlds (OtherWorld.underKey, before the old rules in youCrossed). */
    public static void crossed(ServerPlayer you, ServerLevel from, ServerLevel to) {
        if (!pair(from, to)) {
            return;
        }

        for (BoryaEntity who : from.getEntities(ModEntities.BORYA, b -> b.isAlive())) {
            who.otherWorld().netherTrip().after(who, you, from, to);
        }

        // The player came back before he went after him: nothing to go after.
        for (BoryaEntity who : to.getEntities(ModEntities.BORYA, b -> b.isAlive())) {
            NetherTrip trip = who.otherWorld().netherTrip();
            if (trip.crossing != null && trip.crossing.player().equals(you.getUUID())) {
                trip.crossing = null;
                McFriend.LOGGER.info("Боря: ты вернулся раньше, чем я дошёл до портала — остаюсь тут");
            }
        }
    }

    private void after(BoryaEntity who, ServerPlayer you, ServerLevel from, ServerLevel to) {
        Seen inPortal = this.seen.remove(you.getUUID());
        long now = from.getGameTime();
        if (inPortal == null || now - inPortal.when() > SEEN_FRESH) {
            return;
        }

        boolean intoNether = from.dimension() == Level.OVERWORLD;
        String whyNot = null;
        if (intoNether && !who.switched("ходить за мной")) {
            whyNot = "«ходить за мной» выключено";
        } else if (!intoNether && !this.there(who)) {
            whyNot = "я тут не в походе";
        } else if (who.perished() || who.inFaint() || who.isSleeping()) {
            whyNot = "не могу встать";
        } else if (who.isPassenger()) {
            whyNot = "еду";
        } else if (who.followsOther(you)) {
            whyNot = "иду за " + who.caller().getName().getString() + ", он позвал";
        } else {
            for (Player other : from.players()) {
                if (other.isAlive() && !other.isSpectator() && other.distanceTo(who) < inPortal.far()) {
                    whyNot = "рядом остался " + other.getName().getString() + ", иду за ним";
                    break;
                }
            }
        }

        if (whyNot != null) {
            McFriend.LOGGER.info("Боря: ты ушёл через портал, я за тобой не иду — {}", whyNot);
            return;
        }

        long until = now + (intoNether ? CROSS_FROM_TOP : CROSS_FROM_NETHER);
        this.crossing = new Crossing(from.dimension(), to.dimension(), inPortal.portal(), you.getUUID(), until);
        // Just out of a portal he is on cooldown, and touching a portal on cooldown only renews it.
        who.setPortalCooldown(0);
        McFriend.LOGGER.info("Боря: ты ушёл через портал у {} {} — иду следом", inPortal.portal().toShortString(),
            intoNether ? "в ад" : "назад, в обычный мир");
    }

    /** Every AI tick: in the overworld from OtherWorld.tick, in the Nether from his Nether step. */
    public void tick(BoryaEntity who) {
        if (!(who.level() instanceof ServerLevel level)) {
            return;
        }

        if (this.there && level.dimension() != Level.NETHER) {
            // Moved out of the Nether past a portal (/tp by command): the trip is over.
            this.there = false;
            McFriend.LOGGER.info("Боря: я уже не в аду — поход кончился");
        }

        if (this.crossing != null && level.dimension() != this.crossing.from()) {
            this.crossing = null;
        }

        this.watch(level, who);
        if (this.crossing != null && level.getGameTime() > this.crossing.until()) {
            this.late(level, who, "до портала не дошёл вовремя");
        }

        this.saysArrived(level, who);
        if (this.there(who)) {
            this.catchUp(level, who);
            this.remarks(level, who);
        }
    }

    // Which players near him stand in a Nether portal right now: their move is seen only after it. Into the Nether
    // he goes by the "follow me" button; back he goes with a player in any case, even if the button went off there
    // (Follow turns it off when you stand still for long), since without a player he would be sent home.
    private void watch(ServerLevel level, BoryaEntity who) {
        long now = level.getGameTime();
        this.seen.values().removeIf(one -> now - one.when() > SEEN_FRESH);
        if (!who.switched("ходить за мной") && !this.there(who)) {
            return;
        }

        for (ServerPlayer player : level.players()) {
            double far = player.distanceTo(who);
            if (far <= FOLLOW_FAR && player.isAlive() && !player.isSpectator()) {
                BlockPos portal = portalIn(level, player.getBoundingBox());
                if (portal != null) {
                    this.seen.put(player.getUUID(), new Seen(portal, now, far));
                }
            }
        }
    }

    /** The lowest portal block the box touches, or null. */
    static BlockPos portalIn(Level level, AABB box) {
        BlockPos lower = BlockPos.containing(box.minX, box.minY, box.minZ);
        BlockPos upper = BlockPos.containing(box.maxX, box.maxY, box.maxZ);
        for (BlockPos cell : BlockPos.betweenClosed(lower, upper)) {
            if (level.getBlockState(cell).is(Blocks.NETHER_PORTAL)) {
                BlockPos bottom = cell.immutable();
                for (int step = 0; step < 21 && level.getBlockState(bottom.below()).is(Blocks.NETHER_PORTAL); step++) {
                    bottom = bottom.below();
                }

                return bottom;
            }
        }

        return null;
    }

    /** The portal went out or he did not get there in time. */
    void late(ServerLevel level, BoryaEntity who, String why) {
        Crossing was = this.crossing;
        this.crossing = null;
        if (was.from() == Level.OVERWORLD) {
            ServerPlayer you = level.getServer().getPlayerList().getPlayer(was.player());
            McFriend.LOGGER.info("Боря: за тобой в портал не вышло — {}, дальше как без похода", why);
            if (you != null && !OtherWorld.top(you.level())) {
                who.otherWorld().youCrossed(who, OtherWorld.World.TOP, OtherWorld.World.which2(you.level()));
            }
        } else {
            // The next tick of his (notInOwnWorld), or the server tick in an empty Nether, takes him home.
            this.goHome("за тобой в портал не вышло — " + why);
        }
    }

    private void goHome(String why) {
        this.there = false;
        this.arrived = false;
        this.crossing = null;
        this.alone = 0;
        McFriend.LOGGER.info("Боря: поход в ад кончился — {}, иду домой", why);
    }

    /** Just before a portal moves him: the copy in the new world is made from this state. */
    public void leaving(BoryaEntity who, ResourceKey<Level> into) {
        this.there = into == Level.NETHER;
        this.arrived = true;
        this.alone = 0;
        this.farBehind = 0;
        McFriend.LOGGER.info("Боря: вхожу в портал за тобой — {}", into == Level.NETHER ? "в ад" : "назад, в обычный мир");
    }

    /** After the portal move; null when the portal did not take him (no portal found on the other side). */
    public void left(BoryaEntity who, Entity moved) {
        Crossing was = this.crossing;
        this.crossing = null;
        if (moved == null && was != null) {
            this.there = was.from() == Level.NETHER;
            this.arrived = false;
            McFriend.LOGGER.info("Боря: портал меня не перенёс");
            if (was.from() == Level.OVERWORLD) {
                who.otherWorld().youCrossed(who, OtherWorld.World.TOP, OtherWorld.World.HELL);
            } else {
                this.goHome("портал меня не перенёс");
            }
        }
    }

    /** Every second from the server tick: a Nether without the player sends him home even when it stopped ticking. */
    public static void watch(MinecraftServer server) {
        if (server.getTickCount() % 20 == 0) {
            ServerLevel nether = server.getLevel(Level.NETHER);
            if (nether != null) {
                for (BoryaEntity who : nether.getEntities(ModEntities.BORYA, b -> b.isAlive())) {
                    who.otherWorld().netherTrip().check(nether, who, null);
                }
            }
        }
    }

    /** A player logged off: if he was the one with Borya in the Nether, Borya goes home before his chunks unload. */
    public static void loggedOff(ServerPlayer you, MinecraftServer server) {
        ServerLevel nether = server.getLevel(Level.NETHER);
        // A stopping server saves him where he is; after the start the server tick sends him home if nobody is with
        // him (OwnLoading wakes his chunks), so no world move while the worlds are being saved.
        if (nether != null && you.level() == nether && server.isRunning()) {
            for (BoryaEntity who : nether.getEntities(ModEntities.BORYA, b -> b.isAlive())) {
                who.otherWorld().netherTrip().check(nether, who, you);
            }
        }
    }

    private void check(ServerLevel nether, BoryaEntity who, Player loggingOff) {
        if (this.there) {
            if (this.withYou(nether, who, loggingOff)) {
                this.alone = 0;
                return;
            }

            if (this.crossing != null) {
                if (nether.getGameTime() <= this.crossing.until()) {
                    return;
                }

                this.goHome("за тобой в портал не вышло, а тут никого");
            } else {
                this.alone += loggingOff != null ? ALONE : 20;
                if (this.alone < ALONE) {
                    return;
                }

                this.goHome(loggingOff != null ? loggingOff.getName().getString() + " вышел из игры" : "рядом в аду никого живого");
            }
        }

        who.backFromOtherWorld();
    }

    private boolean withYou(ServerLevel nether, BoryaEntity who, Player loggingOff) {
        for (Player player : nether.players()) {
            if (player != loggingOff && player.isAlive() && !player.isSpectator() && player.distanceTo(who) <= WITH_YOU) {
                return true;
            }
        }

        return false;
    }

    // A line about the new world once he sees the player after the portal.
    private void saysArrived(ServerLevel level, BoryaEntity who) {
        if (!this.arrived) {
            this.sayIn = -1;
            return;
        }

        if (this.sayIn < 0) {
            this.sayIn = who.tickCount + SAY_AFTER;
        }

        if (who.tickCount > this.sayIn + SAY_UNTIL) {
            this.arrived = false;
        } else if (who.tickCount >= this.sayIn && who.tickCount % 10 == 0 && !who.isSleeping() && !who.inFaint()) {
            Player you = level.getNearestPlayer(who, 12.0);
            if (you != null && you.isAlive() && !you.isSpectator() && who.hasLineOfSight(you)) {
                boolean nether = level.dimension() == Level.NETHER;
                if (Remark.say2(who, nether ? Lines.NETHER_ENTER : Lines.NETHER_RETURN, null)) {
                    this.arrived = false;
                    McFriend.LOGGER.info("Боря: {}", nether ? "мы в аду — удивляюсь" : "вернулись из ада — радуюсь");
                }
            }
        }
    }

    // The overworld "no road" move (Teleport.towardYouDat walks out from the player's feet, no heightmap: the
    // Nether's heightmap is its roof) when Follow found no road or he fell far behind.
    private void catchUp(ServerLevel level, BoryaEntity who) {
        if (who.tickCount % 20 != 0) {
            return;
        }

        if (!(who.tasks().current() instanceof Follow track) || who.ordered() || !who.switched("ходить за мной")) {
            this.farBehind = 0;
            return;
        }

        Player you = who.followed(-1.0);
        if (you == null) {
            return;
        }

        this.farBehind = who.distanceTo(you) > FAR_BEHIND ? this.farBehind + 20 : 0;
        if (track.notWillReach(who) || this.farBehind >= FAR_BEHIND_TICKS) {
            BlockPos whereTo = Teleport.towardYouDat(level, who, you);
            if (whereTo != null) {
                who.stop();
                who.teleportTo(whereTo.getX() + 0.5, Terrain.footHeight(level, whereTo), whereTo.getZ() + 0.5);
                who.setDeltaMovement(Vec3.ZERO);
                who.resetFallDistance();
                this.farBehind = 0;
                who.tasks().interrupted(who, "перенёсся к тебе в аду");
                McFriend.LOGGER.info("Боря: в аду к тебе дороги нет — переношусь поближе, {}", whereTo.toShortString());
            }
        }
    }

    // What he sees in the Nether, now and then while the player is near and nothing else is going on.
    private void remarks(ServerLevel level, BoryaEntity who) {
        if (who.tickCount < this.lookIn) {
            return;
        }

        this.lookIn = who.tickCount + 100 + who.getRandom().nextInt(100);
        Task task = who.tasks().current();
        if (this.arrived
            || who.isSleeping()
            || who.inFaint()
            || who.perished()
            || who.ordered()
            || who.isOnFire()
            || who.bubble().say()
            || who.enemy().alert()
            || who.getTarget() != null
            || task instanceof Fight
            || task instanceof Foe) {
            return;
        }

        Player you = level.getNearestPlayer(who, 12.0);
        if (you == null || !you.isAlive() || you.isSpectator() || !Sights.sawYouDat(who, you)) {
            return;
        }

        ResourceLocation sight = this.sight(level, who);
        if (sight != null && Remark.say2(who, sight, null)) {
            return;
        }

        if (who.getRandom().nextInt(4) == 0) {
            Remark.say2(who, Lines.NETHER_AMBIENT, null);
        }
    }

    // A few rays ahead of his eyes, up to 10 blocks.
    private ResourceLocation sight(ServerLevel level, BoryaEntity who) {
        Vec3 eye = who.getEyePosition();
        for (int ray = 0; ray < 5; ray++) {
            Vec3 along = Vec3.directionFromRotation(who.getXRot() + (ray % 3 - 1) * 15.0F, who.getYHeadRot() + (ray - 2) * 22.0F);
            BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(along.scale(10.0)), ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, who));
            if (hit.getType() == HitResult.Type.BLOCK) {
                ResourceLocation kind = seen(level.getBlockState(hit.getBlockPos()));
                if (kind != null) {
                    return kind;
                }
            }
        }

        return null;
    }

    private static ResourceLocation seen(BlockState state) {
        if (state.getFluidState().is(FluidTags.LAVA)) {
            return Lines.NETHER_LAVA;
        } else if (state.is(Blocks.GLOWSTONE) || state.is(Blocks.SHROOMLIGHT)) {
            return Lines.NETHER_GLOWSTONE;
        } else if (state.is(Blocks.NETHER_QUARTZ_ORE)) {
            return Lines.NETHER_QUARTZ;
        } else if (state.is(Blocks.NETHER_GOLD_ORE) || state.is(Blocks.GILDED_BLACKSTONE)) {
            return Lines.NETHER_GOLD;
        } else if (state.is(Blocks.CRIMSON_STEM) || state.is(Blocks.CRIMSON_NYLIUM) || state.is(Blocks.NETHER_WART_BLOCK) || state.is(Blocks.CRIMSON_FUNGUS)) {
            return Lines.NETHER_CRIMSON;
        } else if (state.is(Blocks.WARPED_STEM) || state.is(Blocks.WARPED_NYLIUM) || state.is(Blocks.WARPED_WART_BLOCK) || state.is(Blocks.WARPED_FUNGUS)) {
            return Lines.NETHER_WARPED;
        } else if (state.is(Blocks.SOUL_SAND) || state.is(Blocks.SOUL_SOIL)) {
            return Lines.NETHER_SOUL_SAND;
        } else if (state.is(Blocks.BASALT) || state.is(Blocks.SMOOTH_BASALT) || state.is(Blocks.POLISHED_BASALT)) {
            return Lines.NETHER_BASALT;
        } else {
            return null;
        }
    }

    public void save(CompoundTag tag) {
        tag.putBoolean("походВАд", this.there);
        tag.putBoolean("походПришёл", this.arrived);
    }

    public void load(CompoundTag tag) {
        this.there = tag.getBoolean("походВАд");
        this.arrived = tag.getBoolean("походПришёл");
    }
}
