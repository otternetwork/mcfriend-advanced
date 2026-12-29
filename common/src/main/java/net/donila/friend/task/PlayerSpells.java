package net.donila.friend.task;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.FakePlayers;
import net.donila.friend.platform.Platform;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;

/**
 * Лечение и добрые эффекты от заклинания игрока (Iron's Spells, Ars Nouveau): та же реакция, что на зелье
 * ({@link BoryaEntity#reactToPotion}). Эти моды дают эффект без источника, поэтому по их событию перед заклинанием
 * запоминается игрок, а добрый эффект, пришедший Боре в тот же тик, - от него. События - через отражение.
 * Чтобы чужой эффект (маяк, зелье) в тот же тик не сошёл за подарок: у Ars считается только попадание в самого Борю,
 * у Iron's Spells - только заклинания, что дают добрый эффект другим ({@link #GIFTS}), и только на их расстоянии.
 */
public final class PlayerSpells {
    private static final String IRONS = "io.redspace.ironsspellbooks.api.events.";
    private static final String ARS = "com.hollingsworth.arsnouveau.api.event.";
    /**
     * Заклинание и расстояние до Бори. fortify действует на всех в 8 блоках от игрока; haste - на цель до 32 блоков, но
     * цель выбрана до начала каста и могла отойти. О самой цели событие не говорит.
     */
    private static final Map<String, Double> GIFTS = Map.of(
        "irons_spellbooks:fortify", 8.0,
        "irons_spellbooks:haste", 40.0
    );
    private static WeakReference<Player> caster = new WeakReference<>(null);
    private static double castRange;
    private static long castAt;
    /** Боря, в которого попало заклинание Ars, и когда. */
    private static WeakReference<BoryaEntity> hitBorya = new WeakReference<>(null);
    private static long hitAt;

    private PlayerSpells() {
    }

    private interface Reader {
        void read(Object event) throws ReflectiveOperationException;
    }

    /** listen - шина событий загрузчика (Forge, NeoForge): класс события и обработчик. */
    public static void register(BiConsumer<Class<?>, Consumer<Object>> listen) {
        try {
            if (Platform.get().isModLoaded("irons_spellbooks")) {
                Class<?> casting = Class.forName(IRONS + "SpellOnCastEvent");
                Method caster = casting.getMethod("getEntity");
                Method spell = casting.getMethod("getSpellId");
                listen(listen, casting, event -> cast(caster.invoke(event), GIFTS.get(spell.invoke(event))));
                Class<?> healing = Class.forName(IRONS + "SpellHealEvent");
                Method healer = healing.getMethod("getEntity");
                Method healed = healing.getMethod("getTargetEntity");
                listen(listen, healing, event -> heals(healer.invoke(event), healed.invoke(event)));
            }

            if (Platform.get().isModLoaded("ars_nouveau")) {
                Class<?> resolving = Class.forName(ARS + "EffectResolveEvent$Pre");
                Field shooter = resolving.getField("shooter");
                Field hit = resolving.getField("rayTraceResult");
                Field glyph = resolving.getField("resolveEffect");
                listen(listen, resolving, event -> {
                    if (hit.get(event) instanceof EntityHitResult target) {
                        hits(shooter.get(event), target.getEntity());
                        if ("EffectHeal".equals(glyph.get(event).getClass().getSimpleName())) {
                            heals(shooter.get(event), target.getEntity());
                        }
                    }
                });
            }
        } catch (ReflectiveOperationException | LinkageError error) {
            McFriend.LOGGER.warn("Spells: events not found, Borya does not react to healing spells", error);
        }
    }

    private static void listen(BiConsumer<Class<?>, Consumer<Object>> listen, Class<?> type, Reader reader) {
        listen.accept(type, event -> {
            try {
                reader.read(event);
            } catch (ReflectiveOperationException | RuntimeException error) {
                McFriend.LOGGER.debug("Spells: could not read {}", type.getName(), error);
            }
        });
    }

    /** Заклинание сработает сразу после этого вызова, в этом же тике. range - из GIFTS, null - не подарок. */
    private static void cast(Object who, Double range) {
        if (range != null && who instanceof Player player && real(player)) {
            caster = new WeakReference<>(player);
            castRange = range;
            castAt = player.level().getGameTime();
        }
    }

    /** Глиф Ars подействует на target сразу после этого вызова, в этом же тике. */
    private static void hits(Object who, Object target) {
        if (who instanceof Player player && real(player) && target instanceof BoryaEntity borya) {
            hitBorya = new WeakReference<>(borya);
            hitAt = borya.level().getGameTime();
        }
    }

    /** Заклинание сейчас вылечит target (вызывать до лечения). Целого Борю лечить нечего - молчит. */
    private static void heals(Object who, Object target) {
        if (who instanceof Player player && real(player) && target instanceof BoryaEntity borya && borya.getHealth() < borya.getMaxHealth()) {
            borya.reactToPotion(MobEffects.HEAL.value());
        }
    }

    /** Эффект, который Боря получил только что, - от заклинания игрока. */
    public static boolean castOn(BoryaEntity borya) {
        long now = borya.level().getGameTime();
        if (hitBorya.get() == borya && hitAt == now) {
            return true;
        }

        Player player = caster.get();
        return player != null && player.level() == borya.level() && now == castAt
            && player.distanceTo(borya) <= castRange;
    }

    private static boolean real(Player player) {
        return !player.level().isClientSide() && !FakePlayers.fake(player);
    }
}
