package net.donila.friend.platform;

import java.nio.file.Path;
import java.util.List;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Everything the shared code needs from the mod loader.
 *
 * <p>The shared sources ({@code common/}) never import a loader API. Each loader project
 * installs its own implementation once, at the very start of its entrypoint, and the rest
 * of the mod talks to {@link #get()}. That is what lets the same code be compiled by both
 * the Fabric and the Forge build.
 */
public interface Platform {

    /** Directory the game was started from; the mod keeps its own files below it. */
    Path gameDir();

    /** True in a dev environment (runClient / IDE), false in a shipped instance. */
    boolean isDevelopment();

    /** True when another mod with this id is present. */
    boolean isModLoaded(String modId);

    /** Directory the loader keeps config files in. */
    Path configDir();

    /** Human-readable version of this mod, or {@code "?"} when the loader cannot tell. */
    String modVersion();

    /** {@code Fabric}, {@code Forge} or {@code NeoForge}, for a bug report. */
    String loaderName();

    /** Packet registration and delivery. */
    Network network();

    /** Server game events. */
    Events events();

    /** Loader-side registrations. */
    Registry registry();

    /** Client-side services; only reachable from {@link ClientOnly} code. */
    Client client();

    /** Send a payload to one player, if that player's client can receive it. */
    void sendToPlayer(ServerPlayer player, CustomPacketPayload payload);

    /** True when the given player's client has this payload type registered. */
    boolean canSend(ServerPlayer player, CustomPacketPayload.Type<?> type);

    /** Client side: send a payload to the server. */
    void sendToServer(CustomPacketPayload payload);

    /** Client side: true when the server accepts this payload type. */
    boolean canSendToServer(CustomPacketPayload.Type<?> type);

    /**
     * True when the item says it can do this tool action ({@code "pickaxe_dig"}, {@code "axe_dig"},
     * {@code "shovel_dig"}, {@code "hoe_dig"}, {@code "sword_sweep"}).
     *
     * <p>Forge asks the item for a {@code ToolAction}, NeoForge for an {@code ItemAbility}, so tools of
     * other mods that are neither vanilla classes nor in the tool tags are recognised too. Fabric has no
     * such API and answers false: there the tool tags are the only source.
     */
    boolean canPerformAction(ItemStack stack, String action);

    /**
     * The loader's free-form data on an entity (Forge and NeoForge {@code getPersistentData}), where other mods
     * keep their own keys, such as {@code PreventRemoteMovement}. Fabric has no such data and answers null.
     */
    net.minecraft.nbt.CompoundTag persistentData(net.minecraft.world.entity.Entity who);

    /** Waits until world data saved just now is on disk: NeoForge writes it on another thread. Server thread only. */
    default void awaitDataSaves() {
    }

    /**
     * Curios slots of this entity in Curios' own order, with what lies in them. Empty without the
     * Curios mod (NeoForge) or Accessories (Fabric), or when the entity has no slots. Forge 1.21.1 has
     * neither and keeps this default.
     */
    default List<CurioSlot> curios(LivingEntity who) {
        return List.of();
    }

    /**
     * True when Curios lets this item into that slot: slot tags and validators, the item's own
     * {@code canEquip} and the equip event - the same check as a player's Curios screen.
     */
    default boolean curioFits(LivingEntity who, CurioSlot slot, ItemStack stack) {
        return false;
    }

    /** Puts the item into that slot; an empty stack takes off what lies there. */
    default void setCurio(LivingEntity who, CurioSlot slot, ItemStack stack) {
    }

    static Platform get() {
        Platform platform = Holder.INSTANCE;
        if (platform == null) {
            throw new IllegalStateException("no Platform installed - the loader entrypoint must call Platform.install() first");
        }
        return platform;
    }

    static void install(Platform platform) {
        Holder.INSTANCE = platform;
    }

    /** Holder keeps the mutable static out of the interface itself. */
    final class Holder {
        private static Platform INSTANCE;

        private Holder() {
        }
    }
}
