package net.donila.friend.fabric;

import net.donila.friend.McFriend;
import net.donila.friend.module.emotecraft.EmotecraftBridge;
import net.donila.friend.platform.Platform;
import net.donila.friend.talk.BoryaChat;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.api.ModInitializer;

/**
 * Fabric entrypoint. Installs the loader services and then runs the shared initialisation,
 * so nothing under {@code common/} has to know which loader it is running on.
 */
public final class McFriendFabric implements ModInitializer {

    @Override
    public void onInitialize() {
        Platform.install(new FabricPlatform());
        FabricItemSlots.install();
        net.donila.friend.module.recovery.RecoveryModule.enableHardcoreRevival();
        McFriend.init(() -> {
            EmotecraftBridge.register();
            net.donila.friend.module.voice.BoryaVoice.register();
        });
        ServerMessageEvents.CHAT_MESSAGE.register((message, player, parameters) ->
            BoryaChat.onMessage(player, message.signedContent()));
        if (Platform.get().isModLoaded("plasmovoice")) {
            net.donila.friend.module.voice.McFriendPlasmoVoice.load();
        }
        net.donila.friend.module.exposure.ExposureModule.register(null, "fabric");
        DelightInteraction.register();
        VineryInteraction.register();
        OwnedMobsTruce.register();
        SpectatorEvents.register();
        // Jade sorts its registries on client / server start, after every initializer.
        net.donila.friend.okno.JadeBorya.registerServerData();
    }
}
