package net.donila.friend.report;

import java.util.List;
import java.util.TreeSet;
import java.util.function.Predicate;
import net.donila.friend.module.FriendModules;

/**
 * Ids of the mods Borya works with. A bug report names only these, never the whole mod list. What a module asks
 * for in {@link FriendModules#register} is known by itself; add an id here only for an integration without a module.
 */
public final class ReportMods {
    /** Sorted: the address loses ids from the end when it gets too long. */
    static final List<String> IDS = List.of(
        "accessories", "ad_astra", "ae2", "alexscaves", "alexsmobs", "ars_nouveau", "bettercombat", "bloodmagic",
        "butchercraft", "carryon", "cobblemon", "combat_roll", "combatroll", "cookingforblockheads", "corpse", "create",
        "curios", "dynamictrees", "emotecraft", "entityculling", "exposure", "farmersdelight", "friendsandfoes",
        "functionalstorage", "gravestone", "hardcorerevival", "iceandfire", "immersive_aircraft",
        "immersiveengineering", "ironfurnaces", "irons_spellbooks", "jade", "journeymap", "mekanism", "minecolonies",
        "naturalist", "occultism", "patpat", "pingwheel", "pixelmon", "plasmovoice", "playerrevive", "refinedstorage",
        "scguns", "seasons", "securitycraft", "sereneseasons", "sophisticatedbackpacks", "sophisticatedstorage",
        "storagedrawers", "tacz", "teleportcraft", "tombstone", "toughasnails", "vinery", "voicechat", "watching", "waystones",
        "weather2", "xaerominimap", "zombieawareness"
    );

    private ReportMods() {
    }

    public static List<String> installed(Predicate<String> loaded) {
        TreeSet<String> known = new TreeSet<>(IDS);
        known.addAll(FriendModules.requiredMods());
        return known.stream().filter(loaded).toList();
    }
}
