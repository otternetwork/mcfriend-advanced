package net.donila.friend.neoforge;

import net.donila.friend.entity.BoryaEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sophisticated Backpacks' mob catcher upgrade must not put Borya into a backpack: there is one Borya per world and
 * nothing brings him back if that backpack is lost.
 *
 * <p>Since 3.25.65 the mod refuses mobs tagged {@code c:capturing_not_supported} (Borya is in that tag, see
 * {@code data/c/tags/entity_type}) and tells the player so; the guard is only for the first 1.21.1 builds with the
 * upgrade (3.25.50-3.25.64), which did not read the tag. The mod captures on
 * {@link PlayerInteractEvent.EntityInteractSpecific} (sneak + right click with a backpack) at normal priority without
 * receiving cancelled events, so cancelling it first is enough. {@link InteractionResult#FAIL} does not consume the
 * click, so sneak + right click keeps opening Borya's bag as before.
 */
final class BackpackCaptureGuard {
    private static final Logger LOGGER = LoggerFactory.getLogger("mcfriend");
    private static final String MOD_ID = "sophisticatedbackpacks";
    private static final String BACKPACK_ITEM = "net.p3pp3rf1y.sophisticatedbackpacks.backpack.BackpackItem";
    /** First version whose MobCatcherHandler checks Tags.EntityTypes.CAPTURING_NOT_SUPPORTED. */
    private static final int[] HONOURS_TAG_SINCE = {3, 25, 65};

    private static Class<?> backpackItem;

    private BackpackCaptureGuard() {
    }

    static void register() {
        String version = ModList.get().getModContainerById(MOD_ID)
            .map(container -> container.getModInfo().getVersion().toString())
            .orElse(null);
        if (version == null || !older(version, HONOURS_TAG_SINCE)) return;
        try {
            backpackItem = Class.forName(BACKPACK_ITEM, false, BackpackCaptureGuard.class.getClassLoader());
        } catch (ClassNotFoundException missing) {
            // A renamed class must not open the hole again: then every item of the mod counts as a backpack.
            LOGGER.warn("Sophisticated Backpacks without {}: Borya is guarded against all of its items", BACKPACK_ITEM);
        }
        LOGGER.info("Sophisticated Backpacks {} ignores c:capturing_not_supported: guarding Borya from its mob catcher",
            version);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, PlayerInteractEvent.EntityInteractSpecific.class,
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

    /**
     * True when {@code version} ("3.25.60", or "1.21.1-3.25.60.1200" from a jar name) is below {@code since}.
     * A version that cannot be read counts as older, so Borya stays guarded.
     */
    private static boolean older(String version, int[] since) {
        String own = version.substring(version.lastIndexOf('-') + 1);
        String[] parts = own.split("\\.");
        for (int i = 0; i < since.length; i++) {
            int number;
            try {
                number = i < parts.length ? Integer.parseInt(parts[i]) : 0;
            } catch (NumberFormatException unreadable) {
                return true;
            }
            if (number != since[i]) return number < since[i];
        }
        return false;
    }
}
