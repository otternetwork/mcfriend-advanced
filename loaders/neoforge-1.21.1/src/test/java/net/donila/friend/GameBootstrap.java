package net.donila.friend;

import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.neoforged.fml.loading.LoadingModList;

/** Fills the vanilla registries (items, blocks) without starting a game. Data packs, so tags too, are not loaded. */
public final class GameBootstrap {
    private GameBootstrap() {
    }

    public static void start() {
        // The registries ask the loader which mods add feature flags: none.
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }
}
