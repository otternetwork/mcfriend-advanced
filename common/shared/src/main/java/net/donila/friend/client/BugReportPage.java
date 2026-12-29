package net.donila.friend.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.platform.ClientOnly;
import net.donila.friend.report.BugReportFacts;
import net.donila.friend.report.BugReportLink;
import net.donila.friend.report.ReportState;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

/**
 * The button "Report a bug" of the settings: asks, then opens our GitHub bug form in the browser. The address is built
 * here on the client, nothing of it comes from a server.
 */
@ClientOnly
final class BugReportPage {
    private BugReportPage() {
    }

    static void ask(Screen settings) {
        Minecraft client = Minecraft.getInstance();
        IntegratedServer ownServer = client.getSingleplayerServer();
        if (client.level == null || client.player == null) {
            show(client, settings, ReportState.withoutWorld());
        } else if (ownServer != null) {
            UUID player = client.player.getUUID();
            Supplier<BugReportFacts> read =
                () -> ReportState.onServer(ownServer, ownServer.getPlayerList().getPlayer(player));
            ownServer.submit(read).thenAcceptAsync(facts -> {
                if (client.screen == settings) {
                    show(client, settings, facts);
                }
            }, client);
        } else {
            show(client, settings, onOthersServer(client));
        }
    }

    private static BugReportFacts onOthersServer(Minecraft client) {
        ServerData server = client.getCurrentServer();
        BugReportFacts.Side side =
            server != null && server.isLan() ? BugReportFacts.Side.LAN : BugReportFacts.Side.DEDICATED;
        List<BoryaEntity> seen = new ArrayList<>();
        for (Entity entity : client.level.entitiesForRendering()) {
            if (entity instanceof BoryaEntity borya) {
                seen.add(borya);
            }
        }
        return ReportState.onClient(side, seen, client.player);
    }

    private static void show(Minecraft client, Screen settings, BugReportFacts facts) {
        String address = BugReportLink.address(facts, "");
        client.setScreen(new ConfirmLinkScreen(
            open -> {
                if (open && BugReportLink.ours(address)) {
                    Util.getPlatform().openUri(address);
                }
                client.setScreen(settings);
            },
            Component.translatable("mcfriend.report.button"), Component.translatable("mcfriend.report.message"),
            address, CommonComponents.GUI_CANCEL, true
        ));
    }
}
