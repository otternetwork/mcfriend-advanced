package net.donila.friend.neoforge;

import java.nio.file.Path;
import java.util.List;
import net.donila.friend.platform.Client;
import net.donila.friend.platform.CurioSlot;
import net.donila.friend.platform.Events;
import net.donila.friend.platform.Network;
import net.donila.friend.platform.Platform;
import net.donila.friend.platform.Registry;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.common.ItemAbility;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;

/** NeoForge-реализация сервисов загрузчика, которыми пользуется общий код. */
public final class NeoPlatform implements Platform {

    private final NeoNetwork network;
    private final NeoEvents events = new NeoEvents();
    private final NeoRegistry registry = new NeoRegistry();

    /**
     * Клиентские сервисы; ставятся только в клиентском дистрибутиве.
     *
     * <p>Тип намеренно нейтральный {@link Client}: клиентский класс NeoForge не должен
     * загружаться на выделенном сервере, поэтому его называет только клиентская ветка точки входа.
     */
    private Client client;

    /**
     * Сеть создаётся сразу, потому что она вешает слушатель {@code RegisterPayloadHandlersEvent}:
     * NeoForge регистрирует каналы событием, а не готовым каналом, как Forge.
     */
    NeoPlatform(IEventBus modBus) {
        this.network = new NeoNetwork(modBus);
    }

    void installClient(Client client) {
        this.client = client;
    }

    NeoNetwork neoNetwork() {
        return network;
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
    public Registry registry() {
        return registry;
    }

    @Override
    public Client client() {
        return client;
    }

    @Override
    public Path gameDir() {
        return FMLPaths.GAMEDIR.get();
    }

    @Override
    public boolean isDevelopment() {
        return !FMLEnvironment.production;
    }

    @Override
    public boolean isModLoaded(String modId) {
        return ModList.get().isLoaded(modId);
    }

    @Override
    public Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public String modVersion() {
        return ModList.get()
                .getModContainerById(McFriendNeoForge.MOD_ID)
                .map(container -> container.getModInfo().getVersion().toString())
                .orElse("?");
    }

    @Override
    public String loaderName() {
        return "NeoForge";
    }

    @Override
    public void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        network.sendToPlayer(player, payload);
    }

    @Override
    public boolean canSend(ServerPlayer player, CustomPacketPayload.Type<?> type) {
        return network.canSend(player, type);
    }

    @Override
    public void sendToServer(CustomPacketPayload payload) {
        network.sendToServer(payload);
    }

    @Override
    public boolean canSendToServer(CustomPacketPayload.Type<?> type) {
        return network.canSendToServer(type);
    }

    @Override
    public boolean canPerformAction(ItemStack stack, String action) {
        return stack.canPerformAction(ItemAbility.get(action));
    }

    @Override
    public net.minecraft.nbt.CompoundTag persistentData(net.minecraft.world.entity.Entity who) {
        return who.getPersistentData();
    }

    @Override
    public void awaitDataSaves() {
        try {
            IOUtilities.waitUntilIOWorkerComplete();
        } catch (LinkageError older) {
            // An older NeoForge 21.1 without this helper writes on the server thread: nothing to wait for.
        }
    }

    @Override
    public List<CurioSlot> curios(LivingEntity who) {
        return CuriosAccess.slots(who);
    }

    @Override
    public boolean curioFits(LivingEntity who, CurioSlot slot, ItemStack stack) {
        return CuriosAccess.fits(who, slot, stack);
    }

    @Override
    public void setCurio(LivingEntity who, CurioSlot slot, ItemStack stack) {
        CuriosAccess.set(who, slot, stack);
    }
}
