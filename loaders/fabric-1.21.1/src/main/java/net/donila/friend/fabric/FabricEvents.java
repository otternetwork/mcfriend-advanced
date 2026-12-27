package net.donila.friend.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import net.donila.friend.platform.Events;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;

/** Fabric implementation of the server events used by the shared code. */
public final class FabricEvents implements Events {
    /** Death drops spawn at the player's eyes and have not moved yet when AFTER_DEATH runs. */
    private static final double DROPS_AROUND = 2.0;
    private static final List<BiConsumer<Entity, ServerLevel>> ENTITY_LOAD = new CopyOnWriteArrayList<>();
    private static final List<BiPredicate<Entity, ServerLevel>> ENTITY_JOIN_REFUSE = new CopyOnWriteArrayList<>();
    /** Refused entities waiting for the end of the server tick (server thread only). */
    private static final List<Entity> REFUSED = new ArrayList<>();

    static {
        registerEntityLoad();
    }

    @Override
    public void serverTickStart(Consumer<MinecraftServer> callback) {
        ServerTickEvents.START_SERVER_TICK.register(callback::accept);
    }

    @Override
    public void serverTickEnd(Consumer<MinecraftServer> callback) {
        ServerTickEvents.END_SERVER_TICK.register(callback::accept);
    }

    @Override
    public void worldTickEnd(Consumer<ServerLevel> callback) {
        ServerTickEvents.END_WORLD_TICK.register(callback::accept);
    }

    @Override
    public void serverStarting(Consumer<MinecraftServer> callback) {
        ServerLifecycleEvents.SERVER_STARTING.register(callback::accept);
    }

    @Override
    public void serverStarted(Consumer<MinecraftServer> callback) {
        ServerLifecycleEvents.SERVER_STARTED.register(callback::accept);
    }

    @Override
    public void serverStopping(Consumer<MinecraftServer> callback) {
        ServerLifecycleEvents.SERVER_STOPPING.register(callback::accept);
    }

    @Override
    public void serverStopped(Consumer<MinecraftServer> callback) {
        ServerLifecycleEvents.SERVER_STOPPED.register(callback::accept);
    }

    @Override
    public void playerJoin(BiConsumer<ServerPlayer, MinecraftServer> callback) {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> callback.accept(handler.getPlayer(), server));
    }

    @Override
    public void playerDisconnect(BiConsumer<ServerPlayer, MinecraftServer> callback) {
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> callback.accept(handler.getPlayer(), server));
    }

    @Override
    public void entityLoad(BiConsumer<Entity, ServerLevel> callback) {
        ENTITY_LOAD.add(callback);
    }

    @Override
    public void entityJoinRefuse(BiPredicate<Entity, ServerLevel> callback) {
        ENTITY_JOIN_REFUSE.add(callback);
    }

    /**
     * Fabric's ENTITY_LOAD can't refuse a join, and it runs while the world is still adding the entity: a discard()
     * there leaves the entity in the tick list, or breaks the section iteration of a chunk that is coming into view.
     * So a refused entity is discarded at the end of the server tick, when it sits in the world's lists properly, and
     * the entityLoad listeners never see it.
     */
    private static void registerEntityLoad() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            for (BiPredicate<Entity, ServerLevel> refuse : ENTITY_JOIN_REFUSE) {
                if (refuse.test(entity, world)) {
                    REFUSED.add(entity);
                    return;
                }
            }
            for (BiConsumer<Entity, ServerLevel> callback : ENTITY_LOAD) {
                callback.accept(entity, world);
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (REFUSED.isEmpty()) {
                return;
            }
            List<Entity> refusedNow = List.copyOf(REFUSED);
            REFUSED.clear();
            for (Entity entity : refusedNow) {
                if (!entity.isRemoved()) {
                    entity.discard();
                }
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> REFUSED.clear());
    }

    @Override
    public void entityUnload(BiConsumer<Entity, ServerLevel> callback) {
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> callback.accept(entity, world));
    }

    @Override
    public void useBlock(UseBlockHandler callback) {
        UseBlockCallback.EVENT.register(callback::use);
    }

    @Override
    public void attackBlock(AttackBlockHandler callback) {
        AttackBlockCallback.EVENT.register(callback::attack);
    }

    @Override
    public void blockBroken(BlockBreakHandler callback) {
        PlayerBlockBreakEvents.AFTER.register(callback::broken);
    }

    @Override
    public void registerCommands(CommandHandler callback) {
        CommandRegistrationCallback.EVENT.register(callback::register);
    }

    @Override
    public void attackEntity(AttackEntityHandler callback) {
        AttackEntityCallback.EVENT.register(callback::attack);
    }

    @Override
    public void useEntity(UseEntityHandler callback) {
        UseEntityCallback.EVENT.register(callback::use);
    }

    @Override
    public void useItem(UseItemHandler callback) {
        UseItemCallback.EVENT.register(callback::use);
    }

    @Override
    public void worldLoad(WorldLoadHandler callback) {
        ServerWorldEvents.LOAD.register(callback::loaded);
    }

    @Override
    public void livingDamaged(LivingDamageHandler callback) {
        ServerLivingEntityEvents.AFTER_DAMAGE.register(callback::damaged);
    }

    @Override
    public void livingDeath(LivingDeathHandler callback) {
        ServerLivingEntityEvents.AFTER_DEATH.register(callback::died);
    }

    @Override
    public void playerChangedWorld(PlayerWorldChangeHandler callback) {
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register(callback::changed);
    }

    @Override
    public void playerSleepAttempt(BiConsumer<ServerPlayer, BlockPos> callback) {
        // Called at the start of ServerPlayer.startSleepInBed; an earlier listener's refusal stops the chain before us.
        EntitySleepEvents.ALLOW_SLEEPING.register((player, sleepingPos) -> {
            if (player instanceof ServerPlayer serverPlayer) {
                callback.accept(serverPlayer, sleepingPos);
            }
            return null;
        });
    }

    @Override
    public void playerDeathDrops(BiConsumer<ServerPlayer, List<ItemEntity>> callback) {
        // Fabric has no drops event. AFTER_DEATH for a player runs at the end of ServerPlayer.die, after
        // dropAllDeathLoot: what the death dropped are the item entities at the body that have not ticked yet. A grave
        // mod that took the items (Universal Graves and the like) leaves none; so does keepInventory.
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (!(entity instanceof ServerPlayer player)) {
                return;
            }
            List<ItemEntity> drops = player.serverLevel().getEntitiesOfClass(ItemEntity.class,
                player.getBoundingBox().inflate(DROPS_AROUND), item -> item.isAlive() && item.tickCount == 0 && !item.getItem().isEmpty());
            if (!drops.isEmpty()) {
                callback.accept(player, List.copyOf(drops));
            }
        });
    }
}
