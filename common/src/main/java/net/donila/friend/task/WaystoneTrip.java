package net.donila.friend.task;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.ModEntities;
import net.donila.friend.move.Heat;
import net.donila.friend.move.Terrain;
import net.donila.friend.skills.OpenSkills;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * A player's warp by Waystones (waystone, warp stone, warp scroll, inventory button) takes Borya along when he is
 * following that player, the way a leashed pet goes along. Only inside one world: for another world Waystones moves
 * a mob as a copy, past his own world move, so there he stays and {@link OtherWorld} handles the trip as usual.
 * {@link WaystonesTravel} hands him to Waystones before the warp and calls {@link #arrived} after it; the mod is
 * reached by reflection there.
 */
public final class WaystoneTrip {
    // He goes along only when he is really with you, not on his way to you from afar.
    static final double WITH_YOU = 32.0;
    // A line at most once in two minutes: warping back and forth must not make him chatter.
    static final long LINE_NOT_OFTEN = 2400L;
    private static final Map<UUID, Long> SAID_IN = new ConcurrentHashMap<>();
    private static final String[] ARRIVED = new String[]{
        "Ух, аж в ушах звенит! Я с тобой.",
        "Раз — и мы уже тут. Чудеса!",
        "Не бросил меня — вот спасибо! Куда теперь?"
    };

    private WaystoneTrip() {
    }

    /** Borya to warp along with this player to the given world, or null when he stays where he is. */
    public static BoryaEntity along(ServerPlayer you, ServerLevel whereTo, BlockPos landing) {
        ServerLevel world3 = you.serverLevel();
        if (whereTo != world3) {
            return null;
        }

        for (BoryaEntity who : world3.getEntities(ModEntities.BORYA, b -> b.isAlive())) {
            String whyNot = whyStays(who, world3, you, landing);
            if (whyNot == null) {
                return who;
            }

            if (who.distanceTo(you) <= WITH_YOU) {
                McFriend.LOGGER.info("Боря: ты ушёл через камень, я остаюсь — {}", whyNot);
            }
        }

        return null;
    }

    // Same refusals as the ordinary move to you in Teleport.tick, without the "you are looking his way" one: the warp
    // takes him in plain sight, as it takes a leashed pet.
    private static String whyStays(BoryaEntity who, ServerLevel world3, ServerPlayer you, BlockPos landing) {
        Player nearest = world3.getNearestPlayer(
            who.getX(), who.getY(), who.getZ(), -1.0, who2 -> EntitySelector.NO_SPECTATORS.test(who2) && who2.isAlive()
        );
        Task task2 = who.tasks().current();
        if (!who.switched("ходить за мной")) {
            return "«Иди за мной» выключено";
        } else if (nearest != you || who.distanceTo(you) > WITH_YOU) {
            return "я не с тобой";
        } else if (who.perished() || who.inFaint() || who.isSleeping() || Sleep.timeToSleep(who)) {
            return "мне не до того";
        } else if (who.isPassenger() || who.isVehicle() || who.bed().carry2() || who.ordered() || Teleport.windowOpens(who)) {
            return "меня держат";
        } else if (who.angry()) {
            return "я обижен";
        } else if (task2 != null && !(task2 instanceof NothingToDo) && !(task2 instanceof Follow)) {
            return "занят делом «" + task2.name() + "»";
        } else if (who.byHome() || who.ownMine().inTrip() || who.mine().cannotBehindByYou() || who.onFootAfterDeaths()) {
            return "у меня свой путь";
        } else if (who.weather().inSheltered()) {
            return "в укрытии от дождя";
        } else if (Cramped.underGround(world3, landing) && !OpenSkills.mine()) {
            return "там под землёй, а навыка «Шахта» нет";
        } else {
            return null;
        }
    }

    /**
     * Waystones put him on your very spot. Steps him to a free one beside you (when there is none, he stays where the
     * mod put him: that spot is safe for you) and says a line.
     */
    public static void arrived(BoryaEntity who, ServerPlayer you, String waystone, boolean remarks) {
        ServerLevel world3 = you.serverLevel();
        if (who.level() != world3) {
            return;
        }

        who.tasks().interrupted(who, "через камень с тобой");
        BlockPos near = you.blockPosition();
        for (int dx = -3; dx <= 3; dx += 3) {
            for (int dz = -3; dz <= 3; dz += 3) {
                world3.getChunk(near.offset(dx, 0, dz));
            }
        }

        Heat heat = Heat.of(world3);
        BlockPos beside = Spots.near(
            world3, Spots.of(world3), near, 1, 3, 2, 2, near, who.getBbHeight(), place3 -> Teleport.withoutDangerous(world3, place3, heat)
        );
        who.stop();
        if (beside != null) {
            who.teleportTo(beside.getX() + 0.5, Terrain.footHeight(world3, beside), beside.getZ() + 0.5);
        }

        who.setDeltaMovement(Vec3.ZERO);
        who.resetFallDistance();
        McFriend.LOGGER.info("Боря: через камень с тобой{} — {}", waystone != null ? " к «" + waystone + "»" : "",
            beside != null ? "встал рядом, " + beside.toShortString() : "рядом места нет, стою, где поставили");
        long now2 = world3.getGameTime();
        Long saidIn = SAID_IN.get(who.getUUID());
        if (remarks && (saidIn == null || now2 - saidIn >= LINE_NOT_OFTEN || now2 < saidIn) && !who.bubble().say()) {
            SAID_IN.put(who.getUUID(), now2);
            who.bubble().say2(ARRIVED[who.getRandom().nextInt(ARRIVED.length)]);
        }
    }
}
