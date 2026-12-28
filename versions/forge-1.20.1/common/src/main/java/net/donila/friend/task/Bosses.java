package net.donila.friend.task;

import java.util.Collections;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.module.FriendModule;
import net.donila.friend.module.FriendModules;
import net.donila.friend.talk.Remark;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

// Опасные мобы других модов по тегам (обобщение списка dangerousSpecies у Ice and Fire): тег mcfriend:bosses -
// боссы (L_Ender's Cataclysm, Mowzie's Mobs и всё из c:bosses, на 1.20.1 forge:bosses), mcfriend:dangerous - те, от
// кого он отходит вблизи, как от опасных зверей (призрак Quark; скрипун Vanilla Backport - id minecraft:creaking, его
// не ранить, пока цело его сердце, и драка с ним бесконечна). С ними Боря не дерётся (Fight, Confidence), от босса
// отступает за FLEE блоков, от опасного - как от опасного зверя (7 блоков), через ту же задачу укрытия
// (IntegrationWorld.retreatFrom).
// Враг из мода без тега, но с огромным здоровьем - тоже босс (ModdedStrength).
// Увидев босса или опасного моба впервые, говорит игроку держаться подальше (wildlife_danger, один раз на вид). Ванильные боссы из
// c:bosses (иссушитель, дракон) - по своим правилам (Confidence.weight), не по этому. Приручённых не боится.
// Выключатель bosses=false; теги дополняются датапаком.
public final class Bosses implements FriendModule {
    public static final String ID = "bosses";
    static final double FLEE = 16.0;
    private static final double REMARK = 24.0;
    private static final TagKey<EntityType<?>> BOSSES = TagKey.create(Registries.ENTITY_TYPE, McFriend.id("bosses"));
    private static final TagKey<EntityType<?>> DANGEROUS = TagKey.create(Registries.ENTITY_TYPE, McFriend.id("dangerous"));

    public static void register() {
        FriendModules.register(ID, null, Bosses::new);
        FriendModules.define(ModdedStrength.OPTION, "true");
    }

    @Override
    public String id() {
        return ID;
    }

    static boolean on() {
        return FriendModules.enabled(ID);
    }

    /** Босс другого мода: не драться и держаться за FLEE блоков. */
    static boolean boss(Mob mob) {
        return on() && !"minecraft".equals(species(mob).getNamespace())
            && (mob.getType().is(BOSSES) || ModdedStrength.boss(mob));
    }

    /** Моб из mcfriend:dangerous: не драться и отойти вблизи. */
    static boolean dangerous(Mob mob) {
        return on() && mob.getType().is(DANGEROUS);
    }

    private static ResourceLocation species(Mob mob) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType());
    }

    @Override
    public void tick(BoryaEntity borya) {
        if (borya.tickCount % 40 != 0 || borya.perished() || borya.inFaint() || borya.isSleeping() || borya.bubble().say()
            || borya.level().getNearestPlayer(borya, 16.0) == null) {
            return;
        }

        for (Mob mob : borya.enemy().angry2()) {
            if (!mob.isAlive() || mob.isInvisible() || mob.distanceTo(borya) > REMARK
                || !boss(mob) && !dangerous(mob) || OwnedMobs.byPlayer(mob) || !borya.hasLineOfSight(mob)) {
                continue;
            }

            String key = "remark:" + ID + ":" + species(mob);
            // Про гидру и циклопа Ice and Fire мог уже предупредить WildlifeModule, у него свой ключ.
            String wildlifeKey = "remark:" + species(mob);
            if (borya.diary().remembersWildlife(key) || borya.diary().remembersWildlife(wildlifeKey)) {
                continue;
            }

            if (Remark.say2(borya, McFriend.id("wildlife_danger"), null, Collections.emptySet(), Collections.emptySet(),
                Collections.singletonMap("вещь", mob.getName().getString()))) {
                borya.diary().rememberWildlife(key);
                borya.diary().rememberWildlife(wildlifeKey);
            }
            return;
        }
    }
}
