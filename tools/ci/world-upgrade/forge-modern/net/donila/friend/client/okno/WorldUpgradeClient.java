package net.donila.friend.client.okno;

import net.donila.friend.okno.BoryaWindowOpen;
import net.donila.friend.okno.BoryaWindowState;
import net.donila.friend.platform.Platform;
import net.donila.friend.skills.BoryaSkills;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.donila.friend.settings.Onboarding;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.world.item.Items;

@Mod.EventBusSubscriber(modid = "mcfriend", value = Dist.CLIENT)
public final class WorldUpgradeClient {
    private static final WorldUpgradeClient TEST = new WorldUpgradeClient();
    private Stage stage = Stage.TITLE;
    private long started = System.nanoTime();

    private enum Stage { TITLE, WORLD, WINDOW, DONE }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent.Post event) {
        TEST.tick(Minecraft.getInstance());
    }

    private void tick(Minecraft game) {
        if (this.stage == Stage.DONE) return;
        try {
            long elapsed = (System.nanoTime() - this.started) / 1_000_000;
            require(elapsed < (this.stage == Stage.WORLD ? 180_000 : 25_000),
                "timed out in " + this.stage + ", screen=" + game.screen);
            if (this.stage == Stage.TITLE && game.screen instanceof TitleScreen) {
                Onboarding.markDone();
                game.createWorldOpenFlows().openWorld("ci-upgrade", () -> game.setScreen(new TitleScreen()));
                next(Stage.WORLD);
            } else if (this.stage == Stage.WORLD && game.player != null && game.screen == null) {
                Platform.get().sendToServer(new BoryaWindowOpen());
                next(Stage.WINDOW);
            } else if (this.stage == Stage.WINDOW && game.screen instanceof BoryaWindowScreen window) {
                BoryaWindowState state = BoryaWindowScreen.state;
                if (state == null || elapsed < 750) return;
                require(state.x() == 5 && state.y() == 101 && state.z() == 5, "read the saved companion position");
                require(state.inHand().is(Items.WOODEN_AXE), "read the saved main-hand equipment");
                var arrows = window.getMenu().getSlot(6).getItem();
                require(arrows.is(Items.ARROW) && arrows.getCount() == 13, "read the saved ammunition slot");
                require(BoryaSkills.bagSlots() == 18, "read the saved bag skill");
                requirePictureDrawn();
                System.out.println("CI_WORLD_UPGRADE_CLIENT_OK");
                next(Stage.DONE);
                game.stop();
            }
        } catch (Exception failure) {
            System.err.println("CI_WORLD_UPGRADE_CLIENT_FAILED " + this.stage);
            failure.printStackTrace();
            next(Stage.DONE);
            game.stop();
        }
    }

    /** The live picture of the world: drawing it crashed the game on Forge 1.21.1 up to v1.3.6. */
    private static void requirePictureDrawn() throws ReflectiveOperationException {
        var picture = BoryaCamera.class.getDeclaredField("picture2");
        picture.setAccessible(true);
        require(picture.get(null) != null, "draw the live picture in Borya's window");
        var dropped = BoryaWindowScreen.class.getDeclaredField("imageDropped");
        dropped.setAccessible(true);
        require(!dropped.getBoolean(null), "draw the live picture without a failure");
    }

    private void next(Stage stage) {
        this.stage = stage;
        this.started = System.nanoTime();
    }

    private static void require(boolean passed, String detail) {
        if (!passed) throw new IllegalStateException(detail);
    }
}
