package net.donila.friend.forge;

import net.donila.friend.entity.BoryaEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sophisticated Backpacks' mob catcher upgrade must not put Borya into a backpack: there is one Borya per world and
 * nothing brings him back if that backpack is lost.
 *
 * <p>The mod captures on {@link PlayerInteractEvent.EntityInteractSpecific} (sneak + right click with a backpack) and
 * registers its listener at normal priority without receiving cancelled events, so cancelling it first is enough.
 * {@link InteractionResult#FAIL} does not consume the click, so the client still sends the plain interaction and
 * sneak + right click keeps opening Borya's bag as before. Other items are left alone.
 */
final class BackpackCaptureGuard {
    private static final Logger LOGGER = LoggerFactory.getLogger("mcfriend");
    private static final String MOD_ID = "sophisticatedbackpacks";
    private static final String BACKPACK_ITEM = "net.p3pp3rf1y.sophisticatedbackpacks.backpack.BackpackItem";

    private static Class<?> backpackItem;

    private BackpackCaptureGuard() {
    }

    static void register() {
        if (!ModList.get().isLoaded(MOD_ID)) return;
        try {
            backpackItem = Class.forName(BACKPACK_ITEM, false, BackpackCaptureGuard.class.getClassLoader());
        } catch (ClassNotFoundException missing) {
            // A renamed class must not open the hole again: then every item of the mod counts as a backpack.
            LOGGER.warn("Sophisticated Backpacks without {}: Borya is guarded against all of its items", BACKPACK_ITEM);
        }
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, PlayerInteractEvent.EntityInteractSpecific.class,
            BackpackCaptureGuard::interact);
    }

    private static void interact(PlayerInteractEvent.EntityInteractSpecific event) {
        if (!(event.getTarget() instanceof BoryaEntity) || !backpack(event.getItemStack())) return;
        event.setCancellationResult(InteractionResult.FAIL);
        event.setCanceled(true);
    }

    private static boolean backpack(ItemStack held) {
        if (held.isEmpty()) return false;
        if (backpackItem != null) return backpackItem.isInstance(held.getItem());
        return MOD_ID.equals(BuiltInRegistries.ITEM.getKey(held.getItem()).getNamespace());
    }
}
