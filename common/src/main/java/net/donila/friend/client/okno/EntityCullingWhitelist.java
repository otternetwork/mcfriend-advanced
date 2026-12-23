package net.donila.friend.client.okno;

import net.donila.friend.platform.ClientOnly;

import java.lang.reflect.Field;
import java.util.Set;
import net.donila.friend.McFriend;
import net.donila.friend.entity.ModEntities;
import net.donila.friend.platform.Platform;

/**
 * Освобождает Борю от урезанного тика Entity Culling.
 *
 * <p>С {@code tickCulling} Entity Culling тикает сущность, которую в мире не видно, своим {@code basicTick}:
 * {@code setOldPosAndRot}, {@code tickCount++} и {@code aiStep}, без {@code LivingEntity.baseTick}. Тогда
 * {@code yHeadRotO}/{@code yBodyRotO} стоят на месте, а {@code aiStep} продолжает крутить {@code yHeadRot}, и в окне H
 * голова Бори каждый тик откатывается и поворачивается заново. Типы из {@code tickCullWhitelists} он тикает
 * полностью, поэтому Боря добавляется туда.
 *
 * <p>Зависимость мягкая, только через отражение: {@code EntityCullingModBase.instance.tickCullWhitelists} —
 * изменяемый {@code HashSet<EntityType<?>>}; сам мод лишь дописывает в него типы из конфига на своём первом
 * клиентском тике и при переключении в своём экране настроек, заново не собирает. Поэтому одного добавления
 * на первом клиентском тике хватает. {@code -Dmcfriend.entityCulling.noException=true} отключает это для проверки
 * запасной защиты в окне.
 */
@ClientOnly
final class EntityCullingWhitelist {
    private static final String MOD = "entityculling";
    private static final String BASE = "dev.tr7zw.entityculling.EntityCullingModBase";
    private static final String SKIP = "mcfriend.entityCulling.noException";
    private static boolean done;

    private EntityCullingWhitelist() {
    }

    static void register() {
        // Первый клиентский тик: реестры уже заморожены, а Entity Culling создан ещё при загрузке модов.
        Platform.get().client().tickEnd(client -> {
            if (!done) {
                done = true;
                McFriend.LOGGER.info("Entity Culling: {}", add());
            }
        });
    }

    @SuppressWarnings("unchecked")
    private static String add() {
        if (!Platform.get().isModLoaded(MOD)) {
            return "not loaded, nothing to do";
        }

        if (Boolean.getBoolean(SKIP)) {
            return "mcfriend:borya NOT added to tickCullWhitelists (-D" + SKIP + "=true)";
        }

        try {
            Class<?> base = Class.forName(BASE, true, EntityCullingWhitelist.class.getClassLoader());
            Object instance = base.getField("instance").get(null);
            if (instance == null) {
                return "mcfriend:borya not added to tickCullWhitelists: " + BASE + ".instance is null";
            }

            Field field = base.getField("tickCullWhitelists");
            if (!Set.class.isAssignableFrom(field.getType())) {
                return "mcfriend:borya not added to tickCullWhitelists: unexpected field type " + field.getType().getName();
            }

            Set<Object> whitelist = (Set<Object>)field.get(instance);
            if (whitelist == null) {
                return "mcfriend:borya not added to tickCullWhitelists: the set is null";
            }

            whitelist.add(ModEntities.BORYA);
            return "mcfriend:borya added to tickCullWhitelists, Borya gets full client ticks while culled";
        } catch (ReflectiveOperationException | RuntimeException | LinkageError fault) {
            return "mcfriend:borya not added to tickCullWhitelists: " + fault;
        }
    }
}
