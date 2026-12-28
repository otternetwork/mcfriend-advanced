package net.donila.friend;

import java.util.Arrays;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

/** Fills the vanilla registries (items, blocks) without starting a game. Data packs, so tags too, are not loaded. */
public final class GameBootstrap {
    private GameBootstrap() {
    }

    public static void start() {
        SharedConstants.tryDetectVersion();
        try {
            Bootstrap.bootStrap();
        } catch (ExceptionInInitializerError error) {
            // Forge's last step, after the registries are filled and frozen, sets up its network channels. Their
            // events work only on classes changed by Forge's launcher, which tests run without. Not needed here.
            boolean fromNetworkSetup = Arrays.stream(error.getStackTrace())
                .anyMatch(frame -> frame.getClassName().endsWith(".NetworkHooks"));
            if (!fromNetworkSetup) {
                throw error;
            }
        }
    }
}
