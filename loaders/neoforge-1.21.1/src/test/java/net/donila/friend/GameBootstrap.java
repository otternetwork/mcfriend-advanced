package net.donila.friend;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforge.registries.BaseMappedRegistry;

/** Fills the vanilla registries (items, blocks) without starting a game. Data packs, so tags too, are not loaded. */
public final class GameBootstrap {
    private GameBootstrap() {
    }

    public static void start() {
        // The registries ask the loader which mods add feature flags: none.
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        sendInPackets(BuiltInRegistries.ITEM);
        sendInPackets(BuiltInRegistries.DATA_COMPONENT_TYPE);
    }

    /**
     * NeoForge refuses to write the ids of a registry that isn't marked as synced. In a game NeoForgeRegistriesSetup
     * marks the vanilla ones; here the two that an item in a packet needs.
     */
    private static void sendInPackets(Registry<?> registry) {
        try {
            Method setSync = BaseMappedRegistry.class.getDeclaredMethod("setSync", boolean.class);
            setSync.setAccessible(true);
            setSync.invoke(registry, true);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("NeoForge marks synced registries in another way now", e);
        }
    }
}
