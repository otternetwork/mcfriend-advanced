package net.donila.friend.task;

import net.donila.friend.McFriend;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;

// Жидкости других модов, которые ранят (кислота Alex's Caves): тег mcfriend:harmful_fluids, датапак может дополнить.
// Ходить в любую не воду Боря и так не ходит (Terrain.passable); здесь - копание: в своей шахте он не вскрывает клетку
// рядом с такой жидкостью, как рядом с лавой (Route.heatAfter), руду у неё не берёт, как у воды (Pickaxe.waterBy), и
// замурованный не пробивается в её сторону (WalledIn.lavaBy). Реплик про лаву у такой жидкости нет.
public final class HarmfulFluids {
    private static final TagKey<Fluid> HARMFUL = TagKey.create(Registries.FLUID, McFriend.id("harmful_fluids"));

    private HarmfulFluids() {
    }

    public static boolean is(FluidState fluid) {
        return !fluid.isEmpty() && fluid.is(HARMFUL);
    }
}
