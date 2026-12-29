package net.donila.friend.report;

import java.util.List;
import java.util.function.Predicate;

/**
 * Ids of the mods Borya works with. A bug report names only these, never the whole mod list. Add the id here together
 * with a new integration.
 */
public final class ReportMods {
    /** Sorted: the address loses ids from the end when it gets too long. */
    static final List<String> IDS = List.of(
        "accessories", "ad_astra", "ae2", "alexscaves", "ars_nouveau", "bettercombat", "bloodmagic", "butchercraft",
        "carryon", "cobblemon", "combat_roll", "combatroll", "cookingforblockheads", "corpse", "create", "curios",
        "dynamictrees", "emotecraft", "entityculling", "exposure", "farmersdelight", "friendsandfoes",
        "functionalstorage", "gravestone", "hardcorerevival", "iceandfire", "immersive_aircraft",
        "immersiveengineering", "ironfurnaces", "irons_spellbooks", "jade", "journeymap", "mekanism", "minecolonies",
        "occultism", "patpat", "pingwheel", "plasmovoice", "playerrevive", "refinedstorage", "scguns", "seasons",
        "securitycraft", "sereneseasons", "sophisticatedbackpacks", "sophisticatedstorage", "storagedrawers", "tacz",
        "teleportcraft", "tombstone", "toughasnails", "vinery", "voicechat", "waystones", "weather2",
        "xaerominimap", "zombieawareness"
    );

    private ReportMods() {
    }

    public static List<String> installed(Predicate<String> loaded) {
        return IDS.stream().filter(loaded).toList();
    }
}
