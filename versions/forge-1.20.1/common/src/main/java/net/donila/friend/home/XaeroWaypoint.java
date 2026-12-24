package net.donila.friend.home;

import java.util.List;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.module.FriendModules;
import net.donila.friend.talk.PlayerLanguage;
import net.donila.friend.wheel.Wheel;
import net.donila.friend.wheel.WheelShow;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Borya's home as a waypoint for Xaero's Minimap (and the World Map, which shows the minimap's waypoints): a system
 * chat line in Xaero's share format. A client with the minimap replaces it with "the server shared a waypoint [Add]";
 * the player decides whether to add it. The server cannot tell who has Xaero installed, and a client without it shows
 * the raw line, so it is opt-in ({@code xaero.homeWaypoint} in mcfriend-server.properties) and sent only to a player
 * who asked: the wheel item, or confirming a home in the wheel.
 *
 * <p>Format of Xaero's Minimap 25-26 ({@code WaypointSharingHandler}, same on Forge 1.20.1 and NeoForge 1.21.1):
 * {@code xaero-waypoint:<name>:<initials>:<x>:<y>:<z>:<color>:<rotation>:<yaw>:Internal-<dimension>-waypoints}.
 * Name and initials are escaped as Xaero does (":" is "^col^", "-" is "^min^", "_" is "-", "*" is "^ast^").
 */
public final class XaeroWaypoint {
    public static final String OPTION = "xaero.homeWaypoint";
    public static final String WHEEL = "xaero_метка";
    private static final String PREFIX = "xaero-waypoint:";
    /** WaypointColor.GOLD. */
    private static final int COLOR = 6;
    /** Borya's home is in the overworld (HomeOnMapSync marks it there for JourneyMap as well). */
    private static final String DESTINATION = "Internal-overworld-waypoints";

    private XaeroWaypoint() {
    }

    public static void register() {
        FriendModules.define(OPTION, "false");
    }

    public static boolean enabled() {
        return FriendModules.option(OPTION, false);
    }

    public static void wheel(BoryaEntity borya, List<WheelShow.Answer> answer) {
        if (!enabled()) {
            return;
        }

        String cannot = borya.home().primaryHome() == null ? "Дома нет" : "";
        answer.add(new WheelShow.Answer(WHEEL, "Метка дома для Xaero", cannot.isEmpty(), cannot, Wheel.HOME_FOLDER));
    }

    /** Sends the home to this player; false when the option is off or there is no home. */
    public static boolean send(ServerPlayer player, BoryaEntity borya) {
        HomeMemory.Home home = borya.home().primaryHome();
        if (!enabled() || home == null) {
            return false;
        }

        BlockPos where = standing(player.server.overworld(), home);
        String name = PlayerLanguage.tr(player, "Дом Бори");
        player.sendSystemMessage(Component.literal(line(name, name.substring(0, 1), where)));
        McFriend.LOGGER.info("Боря: метка дома для Xaero игроку {} - {}", player.getGameProfile().getName(), where.toShortString());
        return true;
    }

    // Where a player stands in the middle of the home: the lowest spot from the bottom of the home zone up with a solid
    // block underfoot and room for feet and head. The bottom itself (home.lower()) is the floor or below it, so as a
    // waypoint it pointed into the floor. Chunk not loaded or no such spot - one block above the bottom.
    static BlockPos standing(ServerLevel level, HomeMemory.Home home) {
        BlockPos bottom = BlockPos.containing(home.x(), home.lower(), home.z());
        if (level.isLoaded(bottom)) {
            for (int y = home.lower(); y <= home.top(); y++) {
                BlockPos feet = bottom.atY(y);
                if (level.getBlockState(feet.below()).blocksMotion() && !level.getBlockState(feet).blocksMotion()
                    && !level.getBlockState(feet.above()).blocksMotion()) {
                    return feet;
                }
            }
        }

        return bottom.above();
    }

    static String line(String name, String initials, BlockPos where) {
        return PREFIX + escape(name) + ":" + escape(initials) + ":" + where.getX() + ":" + where.getY() + ":" + where.getZ()
            + ":" + COLOR + ":false:0:" + DESTINATION;
    }

    private static String escape(String text) {
        return text.replace(":", "^col^").replace("-", "^min^").replace("_", "-").replace("*", "^ast^");
    }
}
