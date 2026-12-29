package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.UUID;
import net.donila.friend.GameBootstrap;
import net.donila.friend.WithoutConstructor;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The questions to MineColonies, against a small copy of the interfaces it asks. */
class ColonyRightsTest {
    private static final UUID OFFICER = new UUID(0L, 1L);
    private static final UUID STRANGER = new UUID(0L, 2L);
    private static final Rank OFFICERS = new Rank(true, true);
    private static final Rank NEUTRAL = new Rank(false, false);
    private static ServerPlayer online;

    public enum Action {
        PLACE_BLOCKS,
        BREAK_BLOCKS
    }

    public record Rank(boolean breaks, boolean places) {
        boolean may(Action action) {
            return action == Action.BREAK_BLOCKS ? this.breaks : this.places;
        }
    }

    public interface Rules {
        boolean hasPermission(Player player, Action action);

        boolean hasPermission(Rank rank, Action action);

        Rank getRank(UUID player);
    }

    /** An API without ranks by UUID. */
    public interface OldRules {
        boolean hasPermission(Player player, Action action);
    }

    public interface Colony {
        Object getPermissions();
    }

    public static class Manager {
        private static final Colony HERE = () -> null;

        public static Manager getInstance() {
            return new Manager();
        }

        public Colony getColonyByPosFromWorld(Level level, BlockPos pos) {
            return pos.getX() < 0 ? null : HERE;
        }
    }

    /** Players in the game may do what {@code playerMay} says, everybody else what their rank may. */
    private record FakeRules(boolean playerMay, Rank unknown) implements Rules {
        @Override
        public boolean hasPermission(Player player, Action action) {
            return this.playerMay;
        }

        @Override
        public boolean hasPermission(Rank rank, Action action) {
            return rank.may(action);
        }

        @Override
        public Rank getRank(UUID player) {
            return Map.of(OFFICER, OFFICERS).getOrDefault(player, this.unknown);
        }
    }

    @BeforeAll
    static void startGame() throws ReflectiveOperationException {
        GameBootstrap.start();
        online = WithoutConstructor.make(ServerPlayer.class);
    }

    private static ColonyRights rights() throws ReflectiveOperationException {
        return new ColonyRights(Manager.class, Colony.class, Rules.class, Action.class, Rank.class);
    }

    private static Colony colony(Object rules) {
        return () -> rules;
    }

    @Test
    void anOfflinePlayerIsAskedByRank() throws ReflectiveOperationException {
        ColonyRights rights = rights();
        assertTrue(rights.byUuid());
        Colony colony = colony(new FakeRules(false, NEUTRAL));
        assertTrue(rights.permits(colony, OFFICER, null));
        assertFalse(rights.permits(colony, STRANGER, null));
        assertFalse(rights.permits(colony, null, null));
    }

    @Test
    void anOnlinePlayerIsAskedAsAPlayer() throws ReflectiveOperationException {
        assertTrue(rights().permits(colony(new FakeRules(true, NEUTRAL)), STRANGER, online));
        assertFalse(rights().permits(colony(new FakeRules(false, NEUTRAL)), OFFICER, online));
    }

    @Test
    void neutralNeedsBothRights() throws ReflectiveOperationException {
        assertFalse(rights().permits(colony(new FakeRules(false, new Rank(true, false))), STRANGER, null));
        assertFalse(rights().permits(colony(new FakeRules(false, new Rank(false, true))), STRANGER, null));
        assertTrue(rights().permits(colony(new FakeRules(false, new Rank(true, true))), STRANGER, null));
        assertFalse(rights().permits(colony(new FakeRules(false, null)), STRANGER, null));
    }

    @Test
    void withoutRanksOnlyAPlayerInTheGameCanBeAsked() throws ReflectiveOperationException {
        ColonyRights noMethods = new ColonyRights(Manager.class, Colony.class, OldRules.class, Action.class, Rank.class);
        ColonyRights noRank = new ColonyRights(Manager.class, Colony.class, Rules.class, Action.class, null);
        OldRules yes = (player, action) -> true;
        assertFalse(noMethods.byUuid());
        assertFalse(noRank.byUuid());
        assertTrue(noMethods.permits(colony(yes), null, online));
        assertFalse(noMethods.permits(colony(yes), OFFICER, null));
    }

    @Test
    void anErrorOfTheApiReachesTheCaller() throws ReflectiveOperationException {
        ColonyRights rights = rights();
        Colony broken = () -> {
            throw new IllegalStateException("test");
        };
        assertThrows(ReflectiveOperationException.class, () -> rights.permits(broken, OFFICER, null));
        assertFalse(rights.permits(colony(null), OFFICER, null));
    }

    @Test
    void asksWhoseLandItIs() throws ReflectiveOperationException {
        ColonyRights rights = rights();
        assertEquals(Manager.HERE, rights.colonyAt(null, new BlockPos(16, 64, 0)));
        assertEquals(null, rights.colonyAt(null, new BlockPos(-16, 64, 0)));
    }
}
