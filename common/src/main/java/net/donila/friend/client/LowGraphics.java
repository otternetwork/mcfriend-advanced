package net.donila.friend.client;

import net.donila.friend.platform.ClientOnly;
import net.donila.friend.settings.SettingsFile;

/**
 * Light graphics for weak computers: no blur behind the skill, mine and fight screens (and no fade from the sharp
 * picture into the blurred one), and no live picture of the world in Borya's window (H), which then shows his figure,
 * as it does when its shader cannot load. Only this computer's look, so it is on the appearance page of the settings,
 * which is shown on someone else's server too. In 1.21.1 these screens draw no blur at all (the vanilla menu blur,
 * {@code GameRenderer.processBlurEffect}, is left out so the world stays sharp), so here it only skips the fade.
 *
 * <p>The idea is from Serj-Kir/mcfriend-remake ({@code Settings.lowGraphics}, switched with the G key there); here it
 * is a switch in the mod's settings instead of a key.
 */
@ClientOnly
public final class LowGraphics {
    /** On/off in mcfriend-client.properties, off by default. */
    public static final String KEY = "graphics.low";

    private LowGraphics() {
    }

    public static boolean on() {
        return "true".equalsIgnoreCase(SettingsFile.client().get(KEY, "false"));
    }

    public static void toggle() {
        SettingsFile.client().set(KEY, Boolean.toString(!on()));
    }
}
