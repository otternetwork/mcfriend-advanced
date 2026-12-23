package net.donila.friend.forge;

import net.donila.friend.McFriend;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Blood Magic must not take Borya as a sacrifice: sacrificial value 0 (the Dagger of Sacrifice then does nothing to
 * him, it no longer sets his health to almost zero) and the Well of Suffering blacklist (the ritual skips him). The
 * same as {@code "mcfriend:borya;0"} in {@code sacrificialValues} and {@code "mcfriend:borya"} in
 * {@code wellOfSuffering} of {@code bloodmagic-common.toml}, without editing the server config.
 *
 * <p>Set through Blood Magic's own API by reflection during common setup. Blood Magic applies its config later, in
 * {@code FMLLoadCompleteEvent}, and only adds entries, so a value from the config for Borya still wins. The damage
 * itself is refused in {@code BoryaEntity.isInvulnerableTo} ({@code BloodMagicDamage}) in case this fails.
 */
final class BloodMagicGuard {
    private static final Logger LOGGER = LoggerFactory.getLogger("mcfriend");
    private static final String MOD_ID = "bloodmagic";

    private BloodMagicGuard() {
    }

    static void register(IEventBus modBus) {
        if (!ModList.get().isLoaded(MOD_ID)) return;
        modBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(BloodMagicGuard::protect));
    }

    private static void protect() {
        ResourceLocation borya = McFriend.id("borya");
        try {
            ClassLoader loader = BloodMagicGuard.class.getClassLoader();
            Object api = Class.forName("wayoftime.bloodmagic.impl.BloodMagicAPI", true, loader).getField("INSTANCE").get(null);
            Class<?> apiType = Class.forName("wayoftime.bloodmagic.api.IBloodMagicAPI", true, loader);
            Object values = apiType.getMethod("getValueManager").invoke(api);
            Class.forName("wayoftime.bloodmagic.api.IBloodMagicValueManager", true, loader)
                .getMethod("setSacrificialValue", ResourceLocation.class, int.class).invoke(values, borya, 0);
            Object blacklist = apiType.getMethod("getBlacklist").invoke(api);
            Class.forName("wayoftime.bloodmagic.api.IBloodMagicBlacklist", true, loader)
                .getMethod("addWellOfSuffering", ResourceLocation.class).invoke(blacklist, borya);
            LOGGER.info("Blood Magic: Borya is no sacrifice (value 0, Well of Suffering blacklist)");
        } catch (ReflectiveOperationException | RuntimeException failure) {
            LOGGER.warn("Blood Magic without the expected API: Borya is only guarded by his damage immunity", failure);
        }
    }
}
