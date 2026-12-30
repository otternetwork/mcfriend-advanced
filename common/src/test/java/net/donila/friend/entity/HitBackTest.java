package net.donila.friend.entity;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.donila.friend.GameBootstrap;
import net.minecraft.core.Holder;
import net.minecraft.world.damagesource.DamageScaling;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** His hit on a player who keeps waking him is built on the vanilla mob hit, without data of our own. */
class HitBackTest {
    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    @Test
    void isEquallyStrongOnEveryDifficulty() {
        // ALWAYS, because the hit has no attacker here: a plain source of this type does get stronger.
        Holder<DamageType> scaled = Holder.direct(new DamageType("mob", DamageScaling.ALWAYS, 0.1F));
        assertTrue(new DamageSource(scaled).scalesWithDifficulty());
        assertFalse(new HitBack(scaled, null).scalesWithDifficulty());
    }

    @Test
    void noDamageTypeOfOurOwnMakesTheWorldExperimental() {
        assertNull(HitBackTest.class.getResource("/data/mcfriend/damage_type/borya_hit.json"));
    }
}
