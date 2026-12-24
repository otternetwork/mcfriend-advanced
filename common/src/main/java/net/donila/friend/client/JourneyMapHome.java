package net.donila.friend.client;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import net.donila.friend.McFriend;
import net.donila.friend.home.HomeOnMap;
import net.donila.friend.platform.ClientOnly;
import net.donila.friend.platform.Platform;
import net.donila.friend.settings.SettingsFile;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

/**
 * Borya's home as a marker on the JourneyMap map and minimap (I14). The server sends the place ({@link HomeOnMap}),
 * the marker is a display-only overlay of JourneyMap's client API: it is not a waypoint, so nothing lands in the
 * player's saved waypoints. It follows the home when it moves, goes when the home goes, the switch is turned off or
 * the player leaves the server. Only the overworld.
 *
 * <p>JourneyMap is optional and there is no API jar in the build, so everything goes through reflection. Overlays
 * need no plugin class (no {@code @JourneyMapPlugin}, no Fabric {@code journeymap} entrypoint) in JourneyMap 6
 * (1.20.1 6.0.9 and 1.21.1 6.0.11, API 2.0.0): {@code ClientAPI.getPlugin} makes a holder for any mod id on first use.
 * On Fabric the API is intermediary-mapped like the game, so the vanilla classes passed here match at runtime.
 * JourneyMap drops overlays when it restarts mapping, so the marker is checked once a second and shown again.
 */
@ClientOnly
public final class JourneyMapHome {
    /** On/off in mcfriend-client.properties, on by default. */
    public static final String KEY = "journeymap.home";
    private static final String MOD = "journeymap";
    private static final int EVERY = 20;
    private static final ResourceLocation ICON = ResourceLocation.fromNamespaceAndPath(MOD, "textures/waypoint/icon/waypoint-house-1.png");
    private static final int ICON_SIZE = 16;
    /** Same green as the home zone of the F9 view. */
    private static final int ICON_COLOR = 0x26FF59;

    private static BlockPos home;
    private static Object marker;
    private static BlockPos markerAt;
    private static String markerLabel;
    private static Api api;
    private static boolean broken;
    private static int ticks;

    private JourneyMapHome() {
    }

    public static void register() {
        Platform.get().network().onClient(HomeOnMap.TYPE,(payload, context) -> context.client().execute(() -> home = payload.where()));
        if (!available()) {
            return;
        }
        Platform.get().client().tickEnd(JourneyMapHome::tick);
        Platform.get().client().playDisconnect((handler, client) -> {
            home = null;
            hide();
        });
    }

    /** JourneyMap is installed, so the switch makes sense. */
    public static boolean available() {
        return Platform.get().isModLoaded(MOD);
    }

    public static boolean enabled() {
        return !"false".equalsIgnoreCase(SettingsFile.client().get(KEY, "true"));
    }

    public static void toggle() {
        SettingsFile.client().set(KEY, Boolean.toString(!enabled()));
    }

    private static void tick(Minecraft client) {
        if (broken || ++ticks < EVERY) {
            return;
        }
        ticks = 0;
        if (home == null || !enabled() || client.level == null) {
            hide();
            return;
        }
        String label = Component.translatable("mcfriend.journeymap.home").getString();
        try {
            if (marker != null && home.equals(markerAt) && label.equals(markerLabel) && api().exists(marker)) {
                return;
            }
            api().removeAll();
            marker = api().marker(home, label);
            markerAt = home;
            markerLabel = label;
            api().show(marker);
            if (!api().exists(marker)) {
                // JourneyMap catches and logs its own errors in show(); trying again every second would only repeat them.
                fail(new IllegalStateException("the overlay was not added"));
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            fail(failure);
        }
    }

    private static void hide() {
        if (marker == null) {
            return;
        }
        marker = null;
        markerAt = null;
        markerLabel = null;
        try {
            api().removeAll();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            fail(failure);
        }
    }

    private static void fail(Throwable failure) {
        broken = true;
        marker = null;
        McFriend.LOGGER.warn("Боря: JourneyMap не принял метку дома, метки не будет: {}", failure.toString());
    }

    private static Api api() throws ReflectiveOperationException {
        if (api == null) {
            api = new Api();
        }
        return api;
    }

    /** The calls of JourneyMap's client API that the marker needs, looked up once. */
    private static final class Api {
        private final Object instance;
        private final Method show;
        private final Method exists;
        private final Method removeAll;
        private final Constructor<?> newImage;
        private final Method setColor;
        private final Method centerAnchors;
        private final Constructor<?> newMarker;
        private final Method setDimension;
        private final Method setLabel;
        private final Method setTitle;

        Api() throws ReflectiveOperationException {
            this.instance = Class.forName("journeymap.api.client.impl.ClientAPI").getField("INSTANCE").get(null);
            Class<?> clientApi = Class.forName("journeymap.api.v2.client.IClientAPI");
            Class<?> displayable = Class.forName("journeymap.api.v2.client.display.Displayable");
            this.show = clientApi.getMethod("show", displayable);
            this.exists = clientApi.getMethod("exists", displayable);
            this.removeAll = clientApi.getMethod("removeAll", String.class);
            Class<?> image = Class.forName("journeymap.api.v2.client.model.MapImage");
            this.newImage = image.getConstructor(ResourceLocation.class, int.class, int.class);
            this.setColor = image.getMethod("setColor", int.class);
            this.centerAnchors = image.getMethod("centerAnchors");
            Class<?> markerOverlay = Class.forName("journeymap.api.v2.client.display.MarkerOverlay");
            this.newMarker = markerOverlay.getConstructor(String.class, BlockPos.class, image);
            this.setDimension = markerOverlay.getMethod("setDimension", ResourceKey.class);
            this.setLabel = markerOverlay.getMethod("setLabel", String.class);
            this.setTitle = markerOverlay.getMethod("setTitle", String.class);
        }

        Object marker(BlockPos where, String label) throws ReflectiveOperationException {
            Object icon = this.newImage.newInstance(ICON, ICON_SIZE, ICON_SIZE);
            this.setColor.invoke(icon, ICON_COLOR);
            this.centerAnchors.invoke(icon);
            Object overlay = this.newMarker.newInstance(McFriend.MOD_ID, where, icon);
            this.setDimension.invoke(overlay, Level.OVERWORLD);
            this.setLabel.invoke(overlay, label);
            this.setTitle.invoke(overlay, label);
            return overlay;
        }

        void show(Object overlay) throws ReflectiveOperationException {
            this.show.invoke(this.instance, overlay);
        }

        boolean exists(Object overlay) throws ReflectiveOperationException {
            return (Boolean)this.exists.invoke(this.instance, overlay);
        }

        void removeAll() throws ReflectiveOperationException {
            this.removeAll.invoke(this.instance, McFriend.MOD_ID);
        }
    }
}
