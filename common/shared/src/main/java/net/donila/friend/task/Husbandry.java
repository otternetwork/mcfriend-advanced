package net.donila.friend.task;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.skills.BoryaSkills;
import net.donila.friend.skills.BranchPerks;
import net.donila.friend.skills.BranchPoints;
import net.donila.friend.skills.OpenSkills;
import net.donila.friend.skills.SkillTiers;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.Remark;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.animal.horse.Mule;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Разведение животных кормом и стрижка овец ножницами. */
public final class Husbandry implements Task {
    static final int RANK = 2;
    /**
     * Рука - 4,5 блока от глаз до ближней точки зверя, как у игрока. Раньше мерил 4 блока от места, где стоит, а
     * ходок ставит его в середину клетки: зверь в 2,5 блоках за внутренней гранью забора выходил в 4,005 и бросался.
     */
    private static final double TOOK_OUT = 4.5 * 4.5;
    /** Зверь виден и не дальше 8 блоков: не дошёл - подходит ещё раз (Parcel, seen), а не бросает его после трёх. */
    private static final double SEEN_NEAR = 64.0;
    private static final long LATER = 6000L;
    /** Пару, которой ванильный canMate отказал после кормёжки, не кормит игровые сутки. */
    private static final long NO_MATE = 24000L;
    /** Сам искал и не нашёл, чем заняться: до следующего поиска. */
    private static final long IDLE_PAUSE = 40L;
    /** Корма для них нет вовсе (isFood всегда false): Боря не разводит их и не жалуется, что кормить нечем. */
    private static final TagKey<EntityType<?>> NEVER_BREED =
        TagKey.create(Registries.ENTITY_TYPE, McFriend.id("never_breed"));
    /** Дикие звери, которых он разводит только по просьбе из колеса: сам рыбу и ламинарию на них не тратит. */
    private static final TagKey<EntityType<?>> BREED_ON_REQUEST =
        TagKey.create(Registries.ENTITY_TYPE, McFriend.id("breed_on_request"));
    private static final Predicate<ItemStack> THIS_SHEARS = s -> !s.isEmpty() && s.getItem() instanceof ShearsItem;

    private enum Mode {
        FODDER,
        HAIRCUT,
        FODDER_FROM_CHEST,
        SHEARS_FROM_CHEST
    }

    private Mode mode2;
    private Animal first;
    private Animal second;
    private Sheep sheep;
    private boolean alongFodderFirst;
    private int steamReady;
    private int onPrepPoints;
    private long trackTimeN;
    private long noChestTo;
    private long sayNoAfter;
    /** Взялся за дело по просьбе из колеса: не найдёт, чем заняться, - скажет почему. */
    private boolean askedRun;
    // Кто просил об этой работе; просьба в BoryaEntity проходит раньше, чем он кончает.
    private UUID askedBy;
    private boolean willSay;
    private BlockPos chest;
    private Animal forFodder;
    private final Parcel parcel = new Parcel();
    /** Звери, до которых не дошёл или чья пара не даёт потомства, и до какого тика их не брать. */
    private final Map<UUID, Long> later = new HashMap<>();
    /** Те из later, кого он накормил зря: к ним он дошёл, и «не дойти» - не про них. */
    private final Set<UUID> noMate = new HashSet<>();
    /** Почему последний foundWork не нашёл дела: метка реплики breed_need. */
    private String whyNot = "некого";
    private final ToTheChest toChest = new ToTheChest();

    @Override
    public String name() {
        return "помогает разводить зверей";
    }

    @Override
    public String doing() {
        if (this.mode2 == Mode.HAIRCUT && this.sheep != null) {
            return this.sheep.getName().getString();
        }
        return this.first == null ? "" : this.first.getName().getString();
    }

    @Override
    public int rank() {
        return RANK;
    }

    @Override
    public UUID doneFor(BoryaEntity who) {
        if (who.askedBeast2()) {
            return who.askedBeastBy();
        }
        return who.tasks().current() == this ? this.askedBy : null;
    }

    @Override
    public boolean claims(BoryaEntity who) {
        if (!OpenSkills.husbandry() || !HouseholdChests.mayWork(who)) {
            return false;
        }
        if (!(who.level() instanceof ServerLevel world3)) {
            return false;
        }
        boolean ask = who.askedBeast2();
        if (!ask && world3.getGameTime() < this.trackTimeN) {
            return false;
        }
        BlockPos center = HouseholdChests.center(who);
        if (center == null) {
            return false;
        }

        if (!this.foundWork(world3, who, center, ask)) {
            if (ask) {
                who.resetRequestWordBeast();
            } else {
                // Дел нет - сам смотрит снова через 2 с, а не каждый тик. Просьба из колеса этого не ждёт.
                this.trackTimeN = world3.getGameTime() + IDLE_PAUSE;
            }
            this.sayNotGrip(who, world3, ask);
            return false;
        }
        return true;
    }

    @Override
    public void begin(BoryaEntity who) {
        this.steamReady = 0;
        this.alongFodderFirst = false;
        this.willSay = false;
        this.askedRun = who.askedBeast2();
        this.askedBy = who.askedBeastBy();
        this.parcel.reset();
        // Загон - постройка: к зверю и к сундуку идёт только пешком, ничего не копая (стекло от /fill не помечено как
        // твоё, и раньше он прокапывал в нём дыру, а звери уходили). Нет дороги - Parcel сдаётся, как и раньше.
        who.onFoot(true);
        if (this.mode2 == Mode.FODDER_FROM_CHEST || this.mode2 == Mode.SHEARS_FROM_CHEST) {
            this.toChest.began2(who, this.chest);
        } else if (Remark.say2(who, Lines.HUSBANDRY, this)) {
            this.willSay = true;
        }
        McFriend.LOGGER.info("Боря: занялся животными (режим {})", this.mode2);
    }

    @Override
    public void tick(BoryaEntity who) {
        if (!(who.level() instanceof ServerLevel world3) || this.mode2 == null) {
            this.clearAway(who);
            return;
        }

        // Попросили, когда он уже занялся зверями сам.
        if (who.askedBeast2()) {
            this.askedBy = who.askedBeastBy();
        }

        if (this.mode2 == Mode.FODDER_FROM_CHEST || this.mode2 == Mode.SHEARS_FROM_CHEST) {
            Predicate<ItemStack> filter = this.mode2 == Mode.SHEARS_FROM_CHEST
                ? THIS_SHEARS
                : fodderFor(this.forFodder);
            int howMany = this.mode2 == Mode.SHEARS_FROM_CHEST ? 1 : 8;
            ToTheChest.Result result = this.toChest.tick(world3, who, boxN -> HouseholdChests.takeFromBoxN(who, boxN, filter, howMany));
            if (result == ToTheChest.Result.GO) {
                return;
            }
            if (result == ToTheChest.Result.NOT_STEPPED_TO) {
                this.noChestTo = world3.getGameTime() + 400L;
            }
            this.nextTask(world3, who);
            return;
        }

        if (this.mode2 == Mode.HAIRCUT) {
            this.tickHaircut(world3, who);
            return;
        }

        this.tickFodder(world3, who);
    }

    @Override
    public void end(BoryaEntity who) {
        if (who.level() instanceof ServerLevel world3) {
            this.toChest.closes2(world3);
            int lvl = SkillTiers.tier(OpenSkills.HERD);
            long pause = Math.max(80L, 240L - lvl * 30L);
            if (BranchPerks.exists(OpenSkills.HERD, BranchPerks.APPLE)) {
                pause = (long)(pause * 0.8);
            }
            if (OpenSkills.opens(OpenSkills.BORYA, BoryaSkills.BEAST)) {
                pause = (long)(pause * 0.9);
            }
            this.trackTimeN = world3.getGameTime() + pause;
        }
        who.onFoot(false);
        who.resetRequestWordBeast();
        this.clearAway(who);
    }

    @Override
    public boolean done(BoryaEntity who) {
        return this.mode2 == null;
    }

    private void tickFodder(ServerLevel world3, BoryaEntity who) {
        Animal goals2 = this.alongFodderFirst ? this.second : this.first;
        if (goals2 == null || !readyTowardBreeding(goals2)) {
            this.nextTask(world3, who);
            return;
        }
        if (!reaches(world3, who, goals2)) {
            this.goesTo(world3, who, goals2);
            return;
        }

        who.stop();
        Gaze.eye3(who, goals2.getEyePosition());
        if (!this.willSay && Remark.say2(who, Lines.HUSBANDRY, this)) {
            this.willSay = true;
        }

        Predicate<ItemStack> fodder = fodderFor(goals2);
        // Корм аксолотля - ведро с тропической рыбой: рыбу съели, ведро с водой остаётся, как у игрока.
        boolean fishBucket = HouseholdChests.firstInSack(who, fodder).is(Items.TROPICAL_FISH_BUCKET);
        boolean save = BranchPerks.exists(OpenSkills.HERD, BranchPerks.GOLD_CARROT) && who.getRandom().nextDouble() < 0.35;
        if (!HouseholdChests.existsInSack(who, fodder)) {
            this.nextTask(world3, who);
            return;
        }
        if (!save && !HouseholdChests.spendConsumable(who, fodder, 1)) {
            this.nextTask(world3, who);
            return;
        }
        if (!save && fishBucket) {
            // В полный мешок не влезет - положит под ноги (placedThing).
            HouseholdChests.placedThing(who, new ItemStack(Items.WATER_BUCKET));
        }

        who.swing(InteractionHand.MAIN_HAND);
        Player masterN = HouseholdChests.playerNearby(who, 32.0);
        goals2.setInLove(masterN);
        world3.playSound(null, goals2.blockPosition(), SoundEvents.GENERIC_EAT, SoundSource.NEUTRAL, 0.8F, 1.0F);
        world3.sendParticles(ParticleTypes.HEART, goals2.getX(), goals2.getY() + goals2.getBbHeight() * 0.8, goals2.getZ(), 6, 0.35, 0.25, 0.35, 0.02);

        if (!this.alongFodderFirst) {
            this.alongFodderFirst = true;
            this.parcel.reset();
            return;
        }

        // Спрашивать canMate можно только сейчас: ему нужно, чтобы влюблены были оба.
        if (!this.first.canMate(this.second)) {
            // Если первый успел остыть, пока он шёл ко второму, пара ни при чём: сутки ждёт только настоящий отказ.
            if (this.first.isInLove()) {
                long to = world3.getGameTime() + NO_MATE;
                this.later.put(this.first.getUUID(), to);
                this.later.put(this.second.getUUID(), to);
                this.noMate.add(this.first.getUUID());
                this.noMate.add(this.second.getUUID());
                McFriend.LOGGER.info("Боря: {} - эта пара потомства не даст, сутки не кормлю", this.first.getName().getString());
            }
            this.nextTask(world3, who);
            return;
        }

        this.steamReady++;
        this.countedPoints(who);
        if (this.steamReady >= this.limitSteam()) {
            this.clearAway(who);
            return;
        }
        this.nextTask(world3, who);
    }

    private void tickHaircut(ServerLevel world3, BoryaEntity who) {
        if (this.sheep == null || !this.sheep.isAlive() || !this.sheep.readyForShearing() || !HouseholdChests.existsInSack(who, THIS_SHEARS)) {
            this.nextTask(world3, who);
            return;
        }
        if (!reaches(world3, who, this.sheep)) {
            this.goesTo(world3, who, this.sheep);
            return;
        }

        who.stop();
        Gaze.eye3(who, this.sheep.getEyePosition());
        if (!this.willSay && Remark.say2(who, Lines.HUSBANDRY, this)) {
            this.willSay = true;
        }

        who.swing(InteractionHand.MAIN_HAND);
        // AUDIT-0011: подбирает только то, что выпало от этой стрижки, - вещи, что уже лежали рядом, не трогает.
        AABB nearby = this.sheep.getBoundingBox().inflate(2.0);
        Set<UUID> lay = new HashSet<>();
        for (ItemEntity drop : world3.getEntitiesOfClass(ItemEntity.class, nearby, ItemEntity::isAlive)) {
            lay.add(drop.getUUID());
        }

        this.sheep.shear(SoundSource.NEUTRAL);
        HouseholdChests.wearTool(who, THIS_SHEARS);
        world3.sendParticles(ParticleTypes.HAPPY_VILLAGER, this.sheep.getX(), this.sheep.getY() + 0.7, this.sheep.getZ(), 5, 0.3, 0.2, 0.3, 0.02);

        for (ItemEntity drop : world3.getEntitiesOfClass(ItemEntity.class, nearby, item -> item.isAlive() && !lay.contains(item.getUUID()))) {
            ItemStack st = drop.getItem().copy();
            drop.discard();
            HouseholdChests.placedThing(who, st);
        }

        this.steamReady++;
        this.countedPoints(who);
        if (this.steamReady >= this.limitSteam()) {
            this.clearAway(who);
            return;
        }
        this.nextTask(world3, who);
    }

    private void goesTo(ServerLevel world3, BoryaEntity who, Animal beast) {
        boolean seen = who.distanceToSqr(beast) <= SEEN_NEAR && clear(world3, who, who.getEyePosition(), beast.getEyePosition());
        this.parcel.toward(who, beast.blockPosition(), beast.position(), 1.5, seen);
        if (this.parcel.hopeless()) {
            McFriend.LOGGER.info("Боря: до {} не дойти, оставляю", beast.getName().getString());
            this.later.put(beast.getUUID(), world3.getGameTime() + LATER);
            who.stop();
            this.nextTask(world3, who);
        }
    }

    /**
     * Дотянется ли до зверя, как игрок: близко, и между ними нет стены. Блоки меряются как для руки игрока
     * ({@link Reach}): забор - по виду, в 1 блок, а не по столкновению в 1,5; трава и цветы не мешают. Виден от глаз -
     * да. Нет (поросёнок или курица у самого забора ниже луча) - тянет руку поверх ограды: на высоте макушки к месту
     * над зверем и оттуда вниз к нему. Стекло, стена в два блока или крыша закрывают и глаза, и руку, и тогда он идёт к
     * зверю, а не кормит сквозь стенку.
     */
    private static boolean reaches(ServerLevel world3, BoryaEntity who, Animal beast) {
        if (eyeToBoxSqr(who.getEyePosition(), beast.getBoundingBox()) > TOOK_OUT) {
            return false;
        }
        if (clear(world3, who, who.getEyePosition(), beast.getEyePosition())) {
            return true;
        }
        double armHeight = who.getY() + who.getBbHeight();
        Vec3 head = new Vec3(who.getX(), armHeight, who.getZ());
        Vec3 aboveBeast = new Vec3(beast.getX(), armHeight, beast.getZ());
        Vec3 crown = new Vec3(beast.getX(), beast.getBoundingBox().maxY - 0.05, beast.getZ());
        return clear(world3, who, head, aboveBeast) && clear(world3, who, aboveBeast, crown);
    }

    /** Квадрат расстояния от глаз до ближней точки рамки зверя (0, если глаза внутри неё). */
    private static double eyeToBoxSqr(Vec3 eye, AABB box) {
        double dx = Math.max(0.0, Math.max(box.minX - eye.x, eye.x - box.maxX));
        double dy = Math.max(0.0, Math.max(box.minY - eye.y, eye.y - box.maxY));
        double dz = Math.max(0.0, Math.max(box.minZ - eye.z, eye.z - box.maxZ));
        return dx * dx + dy * dy + dz * dz;
    }

    private static boolean clear(ServerLevel world3, BoryaEntity who, Vec3 from, Vec3 to) {
        return world3.clip(new Reach(from, to, who)).getType() == Type.MISS;
    }

    /** Луч руки: блок без столкновения (трава, цветы) пропускает, остальные - по видимой форме, как у игрока. */
    private static final class Reach extends ClipContext {
        private final CollisionContext near;

        Reach(Vec3 from, Vec3 to, BoryaEntity who) {
            super(from, to, Block.COLLIDER, Fluid.NONE, who);
            this.near = CollisionContext.of(who);
        }

        @Override
        public VoxelShape getBlockShape(BlockState state, BlockGetter level, BlockPos pos) {
            VoxelShape firm = super.getBlockShape(state, level, pos);
            return firm.isEmpty() ? firm : state.getShape(level, pos, this.near);
        }
    }

    private void countedPoints(BoryaEntity who) {
        this.onPrepPoints++;
        if (this.onPrepPoints >= 2) {
            this.onPrepPoints = 0;
            BranchPoints.earned2(who, OpenSkills.HERD, 1);
        }
    }

    private void nextTask(ServerLevel world3, BoryaEntity who) {
        BlockPos ts = HouseholdChests.center(who);
        if (ts == null || !this.foundWork(world3, who, ts, this.askedRun)) {
            if (ts != null) {
                // По просьбе и ещё ни одной пары не свёл (например, оставил недостижимого зверя) - отвечает почему.
                this.sayNotGrip(who, world3, this.askedRun && this.steamReady == 0);
            }
            this.clearAway(who);
            return;
        }
        this.alongFodderFirst = false;
        this.parcel.reset();
        if (this.mode2 == Mode.FODDER_FROM_CHEST || this.mode2 == Mode.SHEARS_FROM_CHEST) {
            this.toChest.began2(who, this.chest);
        }
    }

    private boolean foundWork(ServerLevel world3, BoryaEntity who, BlockPos center, boolean asked) {
        this.mode2 = null;
        this.first = null;
        this.second = null;
        this.sheep = null;
        this.chest = null;
        this.forFodder = null;
        this.whyNot = "некого";

        double r = 8.0 + 2.0 * SkillTiers.tier(OpenSkills.HERD);
        AABB zones = new AABB(center).inflate(r, 4.0, r);
        long now2 = world3.getGameTime();
        this.later.values().removeIf(to -> now2 >= to);
        this.noMate.retainAll(this.later.keySet());
        List<Animal> beast = world3.getEntitiesOfClass(Animal.class, zones,
            a -> readyTowardBreeding(a) && (asked || !a.getType().is(BREED_ON_REQUEST))
                && !this.later.containsKey(a.getUUID()));

        Animal candidateWithoutFodder = null;
        for (int i = 0; i < beast.size(); i++) {
            Animal a = beast.get(i);
            Predicate<ItemStack> fodder = fodderFor(a);
            int inSack = HouseholdChests.howManyInSack(who, fodder);
            for (int j = i + 1; j < beast.size(); j++) {
                Animal b = beast.get(j);
                if (a.getClass() == b.getClass() && a.distanceToSqr(b) <= 64.0) {
                    if (inSack >= 2) {
                        this.mode2 = Mode.FODDER;
                        this.first = a;
                        this.second = b;
                        return true;
                    }
                    if (candidateWithoutFodder == null) {
                        candidateWithoutFodder = a;
                    }
                }
            }
        }

        boolean mayHaircut = BranchPerks.exists(OpenSkills.HERD, BranchPerks.WHEAT);
        Sheep candidateSheep = null;
        if (mayHaircut) {
            List<Sheep> sheep = world3.getEntitiesOfClass(Sheep.class, zones,
                o -> o.isAlive() && o.readyForShearing() && !this.later.containsKey(o.getUUID()));
            if (!sheep.isEmpty()) {
                candidateSheep = sheep.get(0);
                if (HouseholdChests.existsInSack(who, THIS_SHEARS)) {
                    this.mode2 = Mode.HAIRCUT;
                    this.sheep = candidateSheep;
                    return true;
                }
            }
        }

        if (world3.getGameTime() >= this.noChestTo) {
            if (candidateWithoutFodder != null) {
                BlockPos boxN = HouseholdChests.foundChest(who, world3, fodderFor(candidateWithoutFodder));
                if (boxN != null) {
                    this.mode2 = Mode.FODDER_FROM_CHEST;
                    this.chest = boxN;
                    this.forFodder = candidateWithoutFodder;
                    return true;
                }
            }
            if (candidateSheep != null) {
                BlockPos boxN = HouseholdChests.foundChest(who, world3, THIS_SHEARS);
                if (boxN != null) {
                    this.mode2 = Mode.SHEARS_FROM_CHEST;
                    this.chest = boxN;
                    return true;
                }
            }
            if (candidateWithoutFodder != null || candidateSheep != null) {
                this.noChestTo = world3.getGameTime() + 400L;
            }
        }

        if (candidateWithoutFodder != null) {
            this.whyNot = "нет корма";
        } else if (candidateSheep != null) {
            this.whyNot = "нет ножниц";
        } else if (!this.later.isEmpty() && !world3.getEntitiesOfClass(Animal.class, zones,
            a -> a.isAlive() && this.later.containsKey(a.getUUID()) && !this.noMate.contains(a.getUUID())).isEmpty()) {
            this.whyNot = "не дойти";
        }
        return false;
    }

    /**
     * Реплика «не за что взяться» по причине из последнего foundWork: корм, ножницы, не дойти или некого. На просьбу
     * из колеса - всегда, мимо минутной паузы и общей паузы реплики (30 минут). Сам по себе - как раньше: только когда
     * не хватает корма или ножниц, и не чаще раза в минуту.
     */
    private void sayNotGrip(BoryaEntity who, ServerLevel world3, boolean asked) {
        long now2 = world3.getGameTime();
        if (asked) {
            who.said().forgets(Lines.HUSBANDRY_NO);
        } else if (now2 < this.sayNoAfter || !"нет корма".equals(this.whyNot) && !"нет ножниц".equals(this.whyNot)) {
            return;
        }
        // На просьбу из колеса игрок рядом и ждёт ответа: фраза не ждёт, пока Боря его увидит.
        boolean said = asked
            ? Remark.askedReply(who, Lines.HUSBANDRY_NO, this, Set.of(this.whyNot))
            : Remark.say2(who, Lines.HUSBANDRY_NO, this, Set.of(this.whyNot));
        if (said) {
            this.sayNoAfter = now2 + 1200L;
        }
    }

    private static boolean readyTowardBreeding(Animal a) {
        if (!a.isAlive() || a.isBaby() || a.getAge() != 0 || a.isInLove() || Cobblemon.peaceful(a)
            || a.getType().is(NEVER_BREED)) {
            return false;
        }
        // Мул бесплоден, а неприручённые лошади, волки и кошки корм съедят, но пары не составят (canMate).
        if (a instanceof AbstractHorse horse && (horse instanceof Mule || !horse.isTamed())) {
            return false;
        }
        return !(a instanceof TamableAnimal t && (!t.isTame() || t.isOrderedToSit()));
    }

    private static Predicate<ItemStack> fodderFor(Animal a) {
        return s -> !s.isEmpty()
            && !s.is(Items.GOLDEN_APPLE)
            && !s.is(Items.ENCHANTED_GOLDEN_APPLE)
            && a != null
            && a.isFood(s);
    }

    private int limitSteam() {
        int lvl = SkillTiers.tier(OpenSkills.HERD);
        int steam = 1 + Math.max(0, lvl - 2);
        if (BranchPerks.exists(OpenSkills.HERD, BranchPerks.GOLD_CARROT)) {
            steam++;
        }
        return steam;
    }

    private void clearAway(BoryaEntity who) {
        // Иначе он дойдёт до брошенной цели, а что встало на пути, сломает. Чужой поход (приказ, бегство) не трогает.
        if (this.parcel.go2(who)) {
            who.stop();
        }
        this.toChest.stop(who);
        this.mode2 = null;
        this.first = null;
        this.second = null;
        this.sheep = null;
        this.chest = null;
        this.forFodder = null;
        this.alongFodderFirst = false;
        this.parcel.reset();
    }
}
