package net.donila.friend.task;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

// Refined Storage 2.x (NeoForge/Fabric 1.21.1) через рефлексию: сеть узла блока, права игрока по Security
// Manager (как у сетки: PlatformSecurityNetworkComponent.isAllowed), перенос в корневое хранилище сети - сначала
// SIMULATE, потом EXECUTE ровно на принятое количество; засчитывается то, что вернул EXECUTE.
final class RefinedStorageNetwork {
    private final Class<?> containerEntity;
    private final Method containerProvider;
    private final Method containers;
    private final Method nodeOfContainer;
    private final Method networkOfNode;
    private final Class<?> activeNode;
    private final Method isActive;
    private final Method component;
    private final Class<?> storageComponent;
    private final Class<?> securityComponent;
    private final Method isAllowed;
    private final Object insertPermission;
    private final Object extractPermission;
    private final Method itemResource;
    private final Constructor<?> playerActor;
    private final Object simulate;
    private final Object execute;
    private final Method insert;
    private final Method extract;

    RefinedStorageNetwork() throws ReflectiveOperationException {
        containerEntity = type("common.api.support.network.AbstractNetworkNodeContainerBlockEntity");
        containerProvider = containerEntity.getMethod("getContainerProvider");
        containers = type("common.api.support.network.NetworkNodeContainerProvider").getMethod("getContainers");
        nodeOfContainer = type("api.network.node.container.NetworkNodeContainer").getMethod("getNode");
        networkOfNode = type("api.network.node.NetworkNode").getMethod("getNetwork");
        activeNode = type("api.network.impl.node.AbstractNetworkNode");
        isActive = activeNode.getMethod("isActive");
        component = type("api.core.component.ComponentAccessor").getMethod("getComponent", Class.class);
        storageComponent = type("api.network.storage.StorageNetworkComponent");
        securityComponent = type("common.api.security.PlatformSecurityNetworkComponent");
        isAllowed = securityComponent.getMethod("isAllowed", type("api.network.security.Permission"), ServerPlayer.class);
        Class<?> permission = type("common.security.BuiltinPermission");
        insertPermission = permission.getField("INSERT").get(null);
        extractPermission = permission.getField("EXTRACT").get(null);
        itemResource = type("common.support.resource.ItemResource").getMethod("ofItemStack", ItemStack.class);
        playerActor = type("common.api.storage.PlayerActor").getConstructor(Player.class);
        Class<?> action = type("api.core.Action");
        simulate = action.getField("SIMULATE").get(null);
        execute = action.getField("EXECUTE").get(null);
        Class<?> resource = type("api.resource.ResourceKey");
        Class<?> actor = type("api.storage.Actor");
        insert = type("api.storage.InsertableStorage").getMethod("insert", resource, long.class, action, actor);
        extract = type("api.storage.ExtractableStorage").getMethod("extract", resource, long.class, action, actor);
    }

    private static Class<?> type(String suffix) throws ClassNotFoundException {
        return Class.forName("com.refinedmods.refinedstorage." + suffix);
    }

    // Вход в сеть на этом блоке или null: не узел, нет сети, узел выключен (нет энергии, редстоун) или игроку
    // это действие запрещено.
    Port port(BlockEntity host, ServerPlayer player, boolean depositing) throws ReflectiveOperationException {
        if (!containerEntity.isInstance(host)) return null;
        for (Object container : (Iterable<?>) containers.invoke(containerProvider.invoke(host))) {
            Object node = nodeOfContainer.invoke(container);
            if (!activeNode.isInstance(node) || !Boolean.TRUE.equals(isActive.invoke(node))) continue;
            Object network = networkOfNode.invoke(node);
            if (network == null) continue;
            Object security = component.invoke(network, securityComponent);
            Object permission = depositing ? insertPermission : extractPermission;
            if (security == null || !Boolean.TRUE.equals(isAllowed.invoke(security, permission, player))) return null;
            Object storage = component.invoke(network, storageComponent);
            return storage == null ? null : new Port(storage, playerActor.newInstance(player));
        }
        return null;
    }

    // Сколько штук stack (до count) ушло в сеть или пришло из неё.
    int transfer(Port port, ItemStack stack, int count, boolean depositing) throws ReflectiveOperationException {
        if (stack.isEmpty() || count <= 0) return 0;
        Object resource = itemResource.invoke(null, stack);
        Method transfer = depositing ? insert : extract;
        long possible = (long) transfer.invoke(port.storage(), resource, (long) count, simulate, port.actor());
        if (possible <= 0) return 0;
        long done = (long) transfer.invoke(port.storage(), resource, Math.min(possible, count), execute, port.actor());
        return (int) Math.max(0, Math.min(done, count));
    }

    record Port(Object storage, Object actor) {}
}
