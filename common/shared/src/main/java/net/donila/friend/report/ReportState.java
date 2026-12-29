package net.donila.friend.report;

import java.util.ArrayList;
import java.util.List;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.ModEntities;
import net.donila.friend.meter.Meter;
import net.donila.friend.meter.Meters;
import net.donila.friend.meter.Tiredness;
import net.donila.friend.okno.TaskLine;
import net.donila.friend.platform.Platform;
import net.minecraft.SharedConstants;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** Reads what a bug report tells about the game and Borya. */
public final class ReportState {
    private ReportState() {
    }

    /** Server thread. {@code player} chooses among several Boryas. */
    public static BugReportFacts onServer(MinecraftServer server, ServerPlayer player) {
        BugReportFacts.Side side = server.isDedicatedServer() ? BugReportFacts.Side.DEDICATED
            : server.isPublished() || server.getPlayerCount() > 1 ? BugReportFacts.Side.LAN
            : BugReportFacts.Side.SINGLEPLAYER;
        try {
            List<BoryaEntity> loaded = new ArrayList<>();
            for (ServerLevel level : server.getAllLevels()) {
                loaded.addAll(level.getEntities(ModEntities.BORYA, any -> !any.isRemoved()));
            }
            BoryaEntity borya = chosen(loaded, player);
            return borya == null ? withoutBorya(side, BugReportFacts.Condition.NOT_FOUND)
                : fromServer(side, borya, loaded.size());
        } catch (RuntimeException | LinkageError failure) {
            return unreadable(side, failure);
        }
    }

    /** Client of someone else's server: {@code seen} are the Boryas this client knows about. */
    public static BugReportFacts onClient(BugReportFacts.Side side, List<BoryaEntity> seen, Player player) {
        try {
            BoryaEntity borya = chosen(seen, player);
            return borya == null ? facts(side, BugReportFacts.Condition.NOT_FOUND, "", null, null, null, null, true, 0)
                : facts(side, conditionFromOutside(borya), "", health(borya), null, null, null, true, seen.size());
        } catch (RuntimeException | LinkageError failure) {
            return unreadable(side, failure);
        }
    }

    public static BugReportFacts withoutWorld() {
        return withoutBorya(null, BugReportFacts.Condition.NO_WORLD);
    }

    private static BugReportFacts unreadable(BugReportFacts.Side side, Throwable failure) {
        McFriend.LOGGER.warn("Bug report: Borya's state could not be read: {}", failure.getClass().getName());
        return withoutBorya(side, BugReportFacts.Condition.UNREADABLE);
    }

    private static BugReportFacts withoutBorya(BugReportFacts.Side side, BugReportFacts.Condition condition) {
        return facts(side, condition, "", null, null, null, null, false, 0);
    }

    private static BugReportFacts fromServer(BugReportFacts.Side side, BoryaEntity borya, int loaded) {
        return facts(side, condition(borya), TaskLine.from(borya).lines(), health(borya),
            meter(borya, Meters.SATIETY), meter(borya, Meters.ENERGY), mood(borya), false, loaded);
    }

    private static BugReportFacts facts(
        BugReportFacts.Side side, BugReportFacts.Condition condition, String doing, BugReportFacts.Share health,
        BugReportFacts.Share hunger, BugReportFacts.Share energy, BugReportFacts.Mood mood, boolean fromOutside,
        int boryas
    ) {
        Platform platform = Platform.get();
        return new BugReportFacts(
            SharedConstants.getCurrentVersion().getName(), BugReportFacts.Loader.named(platform.loaderName()), side,
            platform.modVersion(), condition, doing, health, hunger, energy, mood, fromOutside, boryas,
            ReportMods.installed(platform::isModLoaded)
        );
    }

    /** The nearest in the player's dimension, otherwise the first; null when there is none. */
    private static BoryaEntity chosen(List<BoryaEntity> loaded, Player player) {
        BoryaEntity nearest = null;
        for (BoryaEntity borya : loaded) {
            if (player != null && borya.level() == player.level()
                && (nearest == null || player.distanceToSqr(borya) < player.distanceToSqr(nearest))) {
                nearest = borya;
            }
        }
        return nearest != null || loaded.isEmpty() ? nearest : loaded.get(0);
    }

    /** Same order as the state line of {@code JadeBorya}. */
    private static BugReportFacts.Condition condition(BoryaEntity borya) {
        if (borya.perished()) return BugReportFacts.Condition.UNCONSCIOUS;
        if (!borya.isAlive()) return BugReportFacts.Condition.DEAD;
        if (borya.inFaint()) return BugReportFacts.Condition.FAINTED;
        if (borya.isSleeping()) return BugReportFacts.Condition.ASLEEP;
        return BugReportFacts.Condition.AWAKE;
    }

    /** A client isn't told that he fainted, so there "awake" would be a guess. */
    private static BugReportFacts.Condition conditionFromOutside(BoryaEntity borya) {
        BugReportFacts.Condition seen = condition(borya);
        return seen == BugReportFacts.Condition.AWAKE ? BugReportFacts.Condition.NOT_KNOWN : seen;
    }

    /** As {@code JadeBorya.mood}. */
    private static BugReportFacts.Mood mood(BoryaEntity borya) {
        if (borya.angry()) return BugReportFacts.Mood.ANGRY;
        if (Tiredness.withoutStrength(borya)) return BugReportFacts.Mood.EXHAUSTED;
        if (Tiredness.tired(borya)) return BugReportFacts.Mood.TIRED;
        return BugReportFacts.Mood.CALM;
    }

    private static BugReportFacts.Share health(BoryaEntity borya) {
        return new BugReportFacts.Share((int) Math.ceil(borya.getHealth()), (int) Math.ceil(borya.getMaxHealth()));
    }

    private static BugReportFacts.Share meter(BoryaEntity borya, String name) {
        Meter meter = borya.meters().get(name);
        return meter == null ? null
            : new BugReportFacts.Share((int) Math.round(meter.value()), (int) Math.round(meter.max()));
    }
}
