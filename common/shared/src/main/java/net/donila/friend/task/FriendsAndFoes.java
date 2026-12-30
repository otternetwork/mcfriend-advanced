package net.donila.friend.task;

import java.util.Map;
import java.util.Set;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.module.FriendModule;
import net.donila.friend.module.FriendModules;
import net.donila.friend.platform.Platform;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.Remark;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;

/**
 * Friends &amp; Foes: первая встреча с существами мода (реплика раз на вид, в дневнике), вопрос о факеле, когда
 * ручной остроликий (glare) ворчит на тёмный угол в доме ({@link HouseWalk#offerDark}), и иллюзионист: его копии -
 * не враги по счёту ({@link Confidence}), а в драке Боря идёт на настоящего ({@link Fight}).
 *
 * <p>Мод необязателен: существ узнаёт по id, а копию, хозяина копии и тёмное место - по открытым методам самого мода
 * ({@link OptionalMethod}); нет метода - нет и поведения. Чего Боря не разводит, не ломает, не топчет и не
 * выбрасывает, - в тегах данных, они работают и с выключенным модулем.
 */
public final class FriendsAndFoes implements FriendModule {
    public static final String ID = "friendsandfoes";
    static final String ILLUSIONS = ID + ".illusions";
    static final String GLARE = ID + ".glare";
    static final String REMARKS = ID + ".remarks";
    static final String SEEN_KEY = "remark:" + ID + ":";
    /** Вид существа -> метка строк в faf_meet.md. Кого здесь нет, о том не говорит. */
    static final Map<String, String> MEETS = Map.of(
        "glare", "остроликий",
        "penguin", "пингвин",
        "crab", "краб",
        "mauler", "прожора",
        "moobloom", "коровоцвет",
        "copper_golem", "медный голем",
        "tuff_golem", "туфовый голем",
        "rascal", "негодник",
        "barnacle", "балянус"
    );
    private static final double NEAR = 12.0;
    private static final double PLAYER_NEAR = 16.0;
    /** Негодник играет с игроком в прятки: Боря говорит о нём, только когда игрок его уже нашёл. */
    private static final double RASCAL_FOUND = 5.0;
    /** Дальше этого настоящий иллюзионист не важнее копии, что рядом. */
    private static final double SMELLS = 16.0;
    private static final String ENTITIES = "com.faboslav.friendsandfoes.common.entity.";
    private static final OptionalMethod IS_ILLUSION = method("IllusionerEntity", "isIllusion");
    private static final OptionalMethod GET_ILLUSIONER = method("IllusionerEntity", "getIllusioner");
    private static final OptionalMethod IS_GRUMPY = method("GlareEntity", "isGrumpy");
    private static final OptionalMethod GET_DARK_SPOT = method("GlareEntity", "getDarkSpotPos");

    private FriendsAndFoes() {
    }

    public static void register() {
        FriendModules.define(ILLUSIONS, "true");
        FriendModules.define(GLARE, "true");
        FriendModules.define(REMARKS, "true");
        FriendModules.register(ID, ID, FriendsAndFoes::new);
    }

    private static OptionalMethod method(String entity, String name) {
        return new OptionalMethod(() -> Platform.get().isModLoaded(ID), ENTITIES + entity, name);
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public void tick(BoryaEntity borya) {
        if (borya.tickCount % 40 != 0 || borya.perished() || borya.inFaint() || borya.isSleeping()
            || borya.warmSpot().sits(borya) || borya.bubble().say() || !borya.tasks().withoutDoes() || borya.runsAwayNow()) {
            return;
        }

        boolean remarks = FriendModules.option(REMARKS, true);
        boolean torches = FriendModules.option(GLARE, true);
        Player player = borya.level().getNearestPlayer(borya, PLAYER_NEAR);
        if (!remarks && !torches || player == null) {
            return;
        }

        for (Mob mob : borya.level().getEntitiesOfClass(Mob.class, borya.getBoundingBox().inflate(NEAR),
            candidate -> candidate.isAlive() && !candidate.isInvisible() && ours(candidate))) {
            if (mob.distanceTo(borya) <= NEAR
                && (torches && asksForTorch(borya, mob) || remarks && meets(borya, mob, player))) {
                return;
            }
        }
    }

    // ---- первая встреча ----

    private static boolean meets(BoryaEntity borya, Mob mob, Player player) {
        String species = path(mob);
        String mark = MEETS.get(species);
        if (mark == null || borya.diary().remembersWildlife(SEEN_KEY + species) || !borya.hasLineOfSight(mob)
            || "rascal".equals(species) && !(player.distanceTo(mob) <= RASCAL_FOUND && player.hasLineOfSight(mob))
            || !Remark.say2(borya, Lines.FAF_MEET, null, Set.of(mark), Set.of(mark))) {
            return false;
        }

        borya.diary().rememberWildlife(SEEN_KEY + species);
        return true;
    }

    // ---- остроликий ----

    /** Остроликий: факелу в его клетке он не помеха, он как раз висит у тёмного места. */
    static boolean glare(Entity entity) {
        return is(entity, "glare");
    }

    private static boolean asksForTorch(BoryaEntity borya, Mob mob) {
        if (!glare(mob) || !(mob instanceof TamableAnimal tamable && tamable.isTame())
            || !Boolean.TRUE.equals(IS_GRUMPY.call(mob)) || !(GET_DARK_SPOT.call(mob) instanceof GlobalPos spot)
            || spot.dimension() != borya.level().dimension()) {
            return false;
        }

        HouseWalk houseWalk = borya.tasks().find(HouseWalk.class);
        BlockPos where = spot.pos();
        return houseWalk != null && houseWalk.offerDark(borya, where.immutable());
    }

    // ---- иллюзионист ----

    /** Копия иллюзиониста: лопается от одного удара, в счёте врагов - ноль. */
    static boolean copy(Entity entity) {
        return is(entity, "illusioner") && seesThroughIllusions() && Boolean.TRUE.equals(IS_ILLUSION.call(entity));
    }

    /**
     * Кого бить вместо выбранной цели: вместо копии - настоящего, если Боря его уже заметил и тот не невидим; вместо
     * невидимого настоящего - ближнюю копию, которую видно. Остальные цели - как есть.
     */
    static Mob realTarget(BoryaEntity who, Mob target) {
        if (target == null || !is(target, "illusioner") || !seesThroughIllusions()) {
            return target;
        }

        if (copy(target)) {
            return GET_ILLUSIONER.call(target) instanceof Mob real && known(who, real) && !SleepGuard.leftBox(who, real)
                ? real : target;
        }

        if (!target.isInvisible()) {
            return target;
        }

        Mob nearestCopy = null;
        for (Mob other : who.enemy().angry2()) {
            if (copy(other) && other.isAlive() && who.enemy().saw2(other) && other.distanceTo(who) <= SMELLS
                && (nearestCopy == null || other.distanceTo(who) < nearestCopy.distanceTo(who))) {
                nearestCopy = other;
            }
        }

        return nearestCopy == null ? target : nearestCopy;
    }

    private static boolean known(BoryaEntity who, Mob real) {
        return real.isAlive() && real.level() == who.level() && !real.isInvisible() && Enemies.angry(real)
            && who.enemy().know(real) && real.distanceTo(who) <= SMELLS;
    }

    /** Цель - настоящий иллюзионист, и рядом с ним хотя бы две копии: есть среди кого узнавать. */
    static boolean realAmongCopies(BoryaEntity who, Mob target) {
        if (!is(target, "illusioner") || !seesThroughIllusions() || copy(target) || target.isInvisible()) {
            return false;
        }

        int copies = 0;
        for (Mob other : who.enemy().angry2()) {
            if (other.isAlive() && other.distanceTo(who) <= SMELLS && copy(other)) {
                copies++;
            }
        }

        return copies >= 2;
    }

    private static boolean seesThroughIllusions() {
        return FriendModules.enabled(ID) && FriendModules.option(ILLUSIONS, true);
    }

    // ---- id ----

    private static boolean ours(Entity entity) {
        return ID.equals(key(entity).getNamespace());
    }

    private static boolean is(Entity entity, String species) {
        ResourceLocation key = key(entity);
        return species.equals(key.getPath()) && ID.equals(key.getNamespace());
    }

    private static String path(Entity entity) {
        return key(entity).getPath();
    }

    private static ResourceLocation key(Entity entity) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
    }
}
