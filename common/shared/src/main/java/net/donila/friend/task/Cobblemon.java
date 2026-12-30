package net.donila.friend.task;

import java.util.Collections;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.module.FriendModule;
import net.donila.friend.module.FriendModules;
import net.donila.friend.talk.Remark;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;

// Мирные существа других модов по тегу mcfriend:peaceful (покемоны Cobblemon и Pixelmon: у каждого мода все
// покемоны - один вид сущности, cobblemon:pokemon и pixelmon:pixelmon, порода - в данных самого покемона). Это не
// враги и не скот: Боря их не бьёт и не боится (Enemies.angry, Threat.threat), не разводит (Husbandry), даже если
// покемон дерётся рядом или игрок его ударил. Модуль один на мод (выключатели cobblemon и pixelmon): увидев дикого
// покемона новой породы этого мода, Боря зовёт игрока посмотреть (wildlife_spotted, раз на породу, не больше
// SPECIES_CAP пород). Чужих покемонов (есть хозяин) не замечает. Выключатель выключает только реплику: мирными
// покемоны остаются всегда. Тег дополняется датапаком.
public final class Cobblemon implements FriendModule {
    public static final String ID = "cobblemon";
    public static final String PIXELMON = "pixelmon";
    private static final double REMARK = 12.0;
    /** Пород, о которых он зовёт посмотреть, - не больше стольких на мод: покемонов около тысячи. */
    private static final int SPECIES_CAP = 20;
    private static final TagKey<EntityType<?>> PEACEFUL = TagKey.create(Registries.ENTITY_TYPE, McFriend.id("peaceful"));
    private final String modId;

    private Cobblemon(String modId) {
        this.modId = modId;
    }

    public static void register() {
        FriendModules.register(ID, ID, () -> new Cobblemon(ID));
        FriendModules.register(PIXELMON, PIXELMON, () -> new Cobblemon(PIXELMON));
    }

    @Override
    public String id() {
        return this.modId;
    }

    /** Существо из mcfriend:peaceful: не враг, не добыча и не скот. */
    public static boolean peaceful(Entity entity) {
        return entity.getType().is(PEACEFUL);
    }

    @Override
    public void tick(BoryaEntity borya) {
        if (borya.tickCount % 40 != 0 || borya.perished() || borya.inFaint() || borya.isSleeping() || borya.bubble().say()
            || borya.warmSpot().sits(borya) || !borya.tasks().withoutDoes() || borya.runsAwayNow()
            || borya.level().getNearestPlayer(borya, 16.0) == null) {
            return;
        }

        String prefix = "remark:" + this.modId + ":";
        if (borya.diary().wildlifeCount(prefix) >= SPECIES_CAP) {
            return;
        }

        for (Mob mob : borya.level().getEntitiesOfClass(Mob.class, borya.getBoundingBox().inflate(REMARK),
            candidate -> candidate.isAlive() && !candidate.isInvisible() && peaceful(candidate) && this.ours(candidate)
                && !owned(candidate))) {
            if (mob.distanceTo(borya) > REMARK || !borya.hasLineOfSight(mob)) {
                continue;
            }

            String key = prefix + species(mob);
            if (borya.diary().remembersWildlife(key)) {
                continue;
            }

            if (Remark.say2(borya, McFriend.id("wildlife_spotted"), null, Collections.emptySet(), Collections.emptySet(),
                Collections.singletonMap("вещь", mob.getName().getString()))) {
                borya.diary().rememberWildlife(key);
            }
            return;
        }
    }

    /** Покемон этого мода: другой мод покемонов говорит о своих сам. */
    private boolean ours(Mob mob) {
        return this.modId.equals(BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getNamespace());
    }

    /** У покемона есть хозяин: он игрока (или тренера), это не находка. */
    private static boolean owned(Mob mob) {
        return mob instanceof OwnableEntity ownable && ownable.getOwnerUUID() != null;
    }

    /** Порода по ключу перевода имени, не по тексту: на любом языке одна. Запятая - разделитель в дневнике. */
    private static String species(Mob mob) {
        Component name = mob.getName();
        String species = name.getContents() instanceof TranslatableContents translatable ? translatable.getKey()
            : name.getString();
        return species.replace(',', ' ');
    }
}
