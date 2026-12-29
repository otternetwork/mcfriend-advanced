package net.donila.friend.client;

import net.donila.friend.platform.ClientOnly;
import net.donila.friend.settings.SettingsFile;

/**
 * Light graphics for weak computers: no fade into the dimmed background when the skill, mine and fight screens open,
 * and no live picture of the world in Borya's window (H), which then shows his figure, as it does when its shader
 * cannot load. Only this computer's look, so it is on the appearance page of the settings, which is shown on someone
 * else's server too. The skill, mine and fight screens draw no blur at all, with this switch on or off: the world
 * behind them stays sharp and is only dimmed.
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
