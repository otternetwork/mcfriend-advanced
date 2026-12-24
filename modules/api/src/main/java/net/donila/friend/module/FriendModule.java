package net.donila.friend.module;

import java.util.UUID;
import net.donila.friend.entity.BoryaEntity;

/** A loader-neutral feature. Hooks run on the game thread. */
public interface FriendModule {
    String id();
    default void init() {}
    default void serverStarted() {}
    default void clientStarted() {}
    default void tick(BoryaEntity borya) {}
    default boolean canPickUp(BoryaEntity borya, UUID player) { return true; }
    /** He sits in this module's vehicle with a player, so his tasks pause as in a boat. */
    default boolean ridesWithPlayer(BoryaEntity borya) { return false; }
}
