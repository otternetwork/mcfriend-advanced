package net.donila.friend.task;

import java.util.Collections;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.module.FriendModule;
import net.donila.friend.module.FriendModules;
import net.donila.friend.talk.Remark;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

// Мирные существа других модов по тегу mcfriend:peaceful (покемоны Cobblemon: у всех один вид сущности
// cobblemon:pokemon, порода - в данных самого покемона). Это не враги и не скот: Боря их не бьёт и не боится
// (Enemies.angry, Threat.threat), не разводит (Husbandry), даже если покемон дерётся рядом или игрок его ударил.
// Увидев покемона впервые, Боря зовёт игрока посмотреть (wildlife_spotted, один раз). Выключатель cobblemon
// выключает только эту реплику: мирными они остаются всегда. Тег дополняется датапаком.
public final class Cobblemon implements FriendModule {
    public static final String ID = "cobblemon";
    private static final double REMARK = 12.0;
    private static final TagKey<EntityType<?>> PEACEFUL = TagKey.create(Registries.ENTITY_TYPE, McFriend.id("peaceful"));

    public static void register() {
        FriendModules.register(ID, ID, Cobblemon::new);
    }

    @Override
    public String id() {
        return ID;
    }

    /** Существо из mcfriend:peaceful: не враг, не добыча и не скот. */
    public static boolean peaceful(Entity entity) {
        return entity.getType().is(PEACEFUL);
    }

    @Override
    public void tick(BoryaEntity borya) {
        if (borya.tickCount % 40 != 0 || borya.perished() || borya.inFaint() || borya.isSleeping() || borya.bubble().say()
            || !borya.tasks().withoutDoes() || borya.runsAwayNow() || borya.level().getNearestPlayer(borya, 16.0) == null) {
            return;
        }

        for (Mob mob : borya.level().getEntitiesOfClass(Mob.class, borya.getBoundingBox().inflate(REMARK),
            candidate -> candidate.isAlive() && !candidate.isInvisible() && peaceful(candidate))) {
            if (mob.distanceTo(borya) > REMARK || !borya.hasLineOfSight(mob)) {
                continue;
            }

            String key = "remark:" + ID + ":" + BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType());
            if (borya.diary().remembersWildlife(key)) {
                return;
            }

            if (Remark.say2(borya, McFriend.id("wildlife_spotted"), null, Collections.emptySet(), Collections.emptySet(),
                Collections.singletonMap("вещь", mob.getName().getString()))) {
                borya.diary().rememberWildlife(key);
            }
            return;
        }
    }
}
