package net.donila.friend.fabric;

import java.nio.file.Path;
import java.util.List;
import net.donila.friend.platform.Client;
import net.donila.friend.platform.CurioSlot;
import net.donila.friend.platform.Events;
import net.donila.friend.platform.Network;
import net.donila.friend.platform.Platform;
import net.donila.friend.platform.Registry;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Fabric implementation of the loader services used by the shared code. */
public final class FabricPlatform implements Platform {

    private final Network network = new FabricNetwork();
    private final Events events = new FabricEvents();
    private final Registry registry = new FabricRegistry();
    private final Client client = new FabricClient();

    @Override
    public Client client() {
        return client;
    }

    @Override
    public Registry registry() {
        return registry;
    }

    @Override
    public Network network() {
        return network;
    }

    @Override
    public Events events() {
        return events;
    }

    @Override
    public Path gameDir() {
        return FabricLoader.getInstance().getGameDir();
    }

    @Override
    public boolean isDevelopment() {
        return FabricLoader.getInstance().isDevelopmentEnvironment();
    }

    @Override
    public boolean isModLoaded(String modId) {
        return FabricLoader.getInstance().isModLoaded(modId);
    }

    @Override
    public Path configDir() {
        return FabricLoader.getInstance().getConfigDir();
    }

    @Override
    public String modVersion() {
        return FabricLoader.getInstance()
                .getModContainer("mcfriend")
                .map(container -> container.getMetadata().getVersion().getFriendlyString())
                .orElse("?");
    }

    @Override
    public String loaderName() {
        return "Fabric";
    }

    @Override
    public void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        ServerPlayNetworking.send(player, payload);
    }

    @Override
    public boolean canSend(ServerPlayer player, CustomPacketPayload.Type<?> type) {
        return ServerPlayNetworking.canSend(player, type);
    }

    @Override
    public void sendToServer(CustomPacketPayload payload) {
        ClientPlayNetworking.send(payload);
    }

    @Override
    public boolean canSendToServer(CustomPacketPayload.Type<?> type) {
        return ClientPlayNetworking.canSend(type);
    }

    /** Fabric has no tool action API: ToolKind falls back to the tool tags and the vanilla classes. */
    @Override
    public boolean canPerformAction(ItemStack stack, String action) {
        return false;
    }

    /** Fabric has no free-form entity data that other mods read: WaitedDrops has nothing to mark there. */
    @Override
    public net.minecraft.nbt.CompoundTag persistentData(net.minecraft.world.entity.Entity who) {
        return null;
    }

    /** No Curios on Fabric: the slots of Accessories instead. */
    @Override
    public List<CurioSlot> curios(LivingEntity who) {
        return AccessoriesAccess.slots(who);
    }

    @Override
    public boolean curioFits(LivingEntity who, CurioSlot slot, ItemStack stack) {
        return AccessoriesAccess.fits(who, slot, stack);
    }

    @Override
    public void setCurio(LivingEntity who, CurioSlot slot, ItemStack stack) {
        AccessoriesAccess.set(who, slot, stack);
    }
}
