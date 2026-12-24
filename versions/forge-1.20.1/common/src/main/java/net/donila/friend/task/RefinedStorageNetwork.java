package net.donila.friend.task;

import java.lang.reflect.Method;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

// Refined Storage 1.12.x (Forge/NeoForge 1.20.1, RS1 API) через рефлексию: сеть узла блока (INetworkNodeProxy),
// права игрока по Security Manager (ISecurityManager.hasPermission, как у сетки), сеть с энергией (canRun) и
// включённый узел (редстоун). Перенос - сначала SIMULATE, потом PERFORM ровно на принятое количество;
// засчитывается то, что сделал PERFORM (остаток при вставке, извлечённое при выдаче).
final class RefinedStorageNetwork {
    private static final int COMPARE_NBT = 1;
    private final Class<?> nodeProxy;
    private final Method nodeOfProxy;
    private final Method isActive;
    private final Method networkOfNode;
    private final Method canRun;
    private final Method securityManager;
    private final Method hasPermission;
    private final Object insertPermission;
    private final Object extractPermission;
    private final Object simulate;
    private final Object perform;
    private final Method insert;
    private final Method extract;

    RefinedStorageNetwork() throws ReflectiveOperationException {
        nodeProxy = type("network.node.INetworkNodeProxy");
        nodeOfProxy = nodeProxy.getMethod("getNode");
        Class<?> node = type("network.node.INetworkNode");
        isActive = node.getMethod("isActive");
        networkOfNode = node.getMethod("getNetwork");
        Class<?> network = type("network.INetwork");
        canRun = network.getMethod("canRun");
        securityManager = network.getMethod("getSecurityManager");
        Class<?> permission = type("network.security.Permission");
        hasPermission = type("network.security.ISecurityManager").getMethod("hasPermission", permission, Player.class);
        insertPermission = permission.getField("INSERT").get(null);
        extractPermission = permission.getField("EXTRACT").get(null);
        Class<?> action = type("util.Action");
        simulate = action.getField("SIMULATE").get(null);
        perform = action.getField("PERFORM").get(null);
        insert = network.getMethod("insertItem", ItemStack.class, int.class, action);
        extract = network.getMethod("extractItem", ItemStack.class, int.class, int.class, action);
    }

    private static Class<?> type(String suffix) throws ClassNotFoundException {
        return Class.forName("com.refinedmods.refinedstorage.api." + suffix);
    }

    // Вход в сеть на этом блоке или null: не узел, нет сети, сеть без энергии, узел выключен редстоуном или
    // игроку это действие запрещено.
    Port port(BlockEntity host, ServerPlayer player, boolean depositing) throws ReflectiveOperationException {
        if (!nodeProxy.isInstance(host)) return null;
        Object node = nodeOfProxy.invoke(host);
        if (node == null || !Boolean.TRUE.equals(isActive.invoke(node))) return null;
        Object network = networkOfNode.invoke(node);
        if (network == null || !Boolean.TRUE.equals(canRun.invoke(network))) return null;
        Object security = securityManager.invoke(network);
        Object permission = depositing ? insertPermission : extractPermission;
        if (security == null || !Boolean.TRUE.equals(hasPermission.invoke(security, permission, player))) return null;
        return new Port(network);
    }

    // Сколько штук stack (до count) ушло в сеть или пришло из неё.
    int transfer(Port port, ItemStack stack, int count, boolean depositing) throws ReflectiveOperationException {
        if (stack.isEmpty() || count <= 0) return 0;
        return depositing ? insert(port.network(), stack, count) : extract(port.network(), stack, count);
    }

    private int insert(Object network, ItemStack stack, int count) throws ReflectiveOperationException {
        ItemStack remainder = (ItemStack) insert.invoke(network, stack.copy(), count, simulate);
        int possible = count - Math.min(count, remainder.getCount());
        if (possible <= 0) return 0;
        ItemStack left = (ItemStack) insert.invoke(network, stack.copy(), possible, perform);
        return possible - Math.min(possible, left.getCount());
    }

    private int extract(Object network, ItemStack stack, int count) throws ReflectiveOperationException {
        ItemStack possible = (ItemStack) extract.invoke(network, stack.copy(), count, COMPARE_NBT, simulate);
        if (possible.isEmpty()) return 0;
        ItemStack taken = (ItemStack) extract.invoke(network, stack.copy(), Math.min(count, possible.getCount()),
            COMPARE_NBT, perform);
        return Math.min(count, taken.getCount());
    }

    record Port(Object network) {}
}
