package net.donila.friend.task;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.donila.friend.McFriend;
import net.donila.friend.module.delight.DelightModule;
import net.donila.friend.module.vinery.VineryModule;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.skills.BoryaSkills;
import net.donila.friend.skills.BranchPerks;
import net.donila.friend.skills.BranchPoints;
import net.donila.friend.skills.OpenSkills;
import net.donila.friend.skills.SkillTiers;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.Remark;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Уход за грядками: сбор урожая, арбузов/тыкв и тростника, посев и мотыгой - только вытоптанное в грядках. */
public final class Farming implements Task {
    static final int RANK = 2;
    private static final double TOOK_OUT = 6.25;
    private static final long LATER = 6000L;
    // Грядки, которые Боря не убирает: мята Pixelmon (обычный CropBlock) даёт одну случайную мяту без семян -
    // собрал бы и не пересадил, а на пустую грядку посадил бы пшеницу. Датапак дополнит.
    private static final TagKey<Block> NEVER_HARVEST = TagKey.create(Registries.BLOCK, McFriend.id("never_harvest"));

    static final Map<Item, Block> SOWING = Map.of(
        Items.WHEAT_SEEDS, Blocks.WHEAT,
        Items.CARROT, Blocks.CARROTS,
        Items.POTATO, Blocks.POTATOES,
        Items.BEETROOT_SEEDS, Blocks.BEETROOTS,
        Items.MELON_SEEDS, Blocks.MELON_STEM,
        Items.PUMPKIN_SEEDS, Blocks.PUMPKIN_STEM,
        Items.TORCHFLOWER_SEEDS, Blocks.TORCHFLOWER_CROP,
        Items.PITCHER_POD, Blocks.PITCHER_CROP
    );

    private static final Predicate<ItemStack> THIS_SEEDS = s -> !s.isEmpty() && SOWING.containsKey(s.getItem());
    private static final Predicate<ItemStack> THIS_HOE = s -> !s.isEmpty() && s.getItem() instanceof HoeItem;

    /** Сам искал и не нашёл, чем заняться: до следующего поиска. */
    private static final long IDLE_PAUSE = 40L;

    private enum Task {
        WITH_TAKE,
        PICK_TOMATO,
        GATHER_WILD,
        PICK_GRAPES,
        FRUIT,
        REEDS,
        PLANTED,
        TILL,
        SEEDS_FROM_CHEST,
        HOE_FROM_CHEST
    }

    private record Goal(BlockPos where, Task task2) {
    }

    private Goal goals2;
    private int wait;
    private int made;
    private int tomatoes;
    private int grapes;
    private final java.util.Set<BlockPos> rejected = new java.util.HashSet<>();
    /** Клетки, до которых не дошёл, и до какого тика их не брать. */
    private final Map<BlockPos, Long> later = new HashMap<>();
    private int onPrepPoints;
    private long trackTimeN;
    private long noChestTo;
    /** Почему последний foundGoals не нашёл дела: метка реплики farm_need. */
    private String whyNot = "нечего";
    /** Взялся за грядки по просьбе из колеса: не найдёт, чем заняться, - скажет почему. */
    private boolean askedRun;
    // Кто просил об этой работе; просьба в BoryaEntity проходит раньше, чем он кончает.
    private UUID askedBy;
    private boolean willSay;
    private final Parcel parcel = new Parcel();
    private final ToTheChest toChest = new ToTheChest();

    @Override
    public String name() {
        return "помогает на грядках";
    }

    @Override
    public String doing() {
        return this.goals2 == null ? "" : this.goals2.where().toShortString();
    }

    @Override
    public int rank() {
        return RANK;
    }

    @Override
    public UUID doneFor(BoryaEntity who) {
        if (who.askedBed2()) {
            return who.askedBedBy();
        }
        return who.tasks().current() == this ? this.askedBy : null;
    }

    @Override
    public boolean claims(BoryaEntity who) {
        if (!OpenSkills.garden() || !HouseholdChests.mayWork(who)) {
            return false;
        }
        if (!(who.level() instanceof ServerLevel world3)) {
            return false;
        }
        boolean ask = who.askedBed2();
        if (!ask && world3.getGameTime() < this.trackTimeN) {
            return false;
        }
        BlockPos center = center(who);
        if (center == null) {
            return false;
        }

        Goal foundItem = this.foundGoals(world3, who, center, ask);
        if (foundItem == null) {
            if (ask) {
                who.resetRequestWordBed();
                this.answerAsk(world3, who, center, false);
            } else {
                // Дел нет - сам смотрит снова через 2 с, а не каждый тик. Просьба из колеса этого не ждёт.
                this.trackTimeN = world3.getGameTime() + IDLE_PAUSE;
            }
            return false;
        }
        this.goals2 = foundItem;
        this.askedRun = ask;
        this.askedBy = who.askedBedBy();
        return true;
    }

    @Override
    public void begin(BoryaEntity who) {
        this.made = 0;
        this.tomatoes = 0;
        this.grapes = 0;
        this.rejected.clear();
        this.wait = 0;
        this.willSay = false;
        this.parcel.reset();
        if (this.goals2 != null && (this.goals2.task2() == Task.SEEDS_FROM_CHEST || this.goals2.task2() == Task.HOE_FROM_CHEST)) {
            this.toChest.began2(who, this.goals2.where());
        } else if (Remark.say2(who, Lines.FARMING, this)) {
            this.willSay = true;
        }
        McFriend.LOGGER.info("Боря: пошёл помогать на грядках (цель {}, дело {})",
            this.goals2 == null ? "-" : this.goals2.where().toShortString(),
            this.goals2 == null ? "-" : this.goals2.task2());
    }

    @Override
    public void tick(BoryaEntity who) {
        if (this.goals2 == null || !(who.level() instanceof ServerLevel world3)) {
            return;
        }

        // Попросили, когда он уже взялся за грядки сам: ответ нужен и тут, а end() просьбу снимет.
        if (who.askedBed2()) {
            this.askedRun = true;
            this.askedBy = who.askedBedBy();
        }

        if (this.goals2.task2() == Task.SEEDS_FROM_CHEST || this.goals2.task2() == Task.HOE_FROM_CHEST) {
            Predicate<ItemStack> what = this.goals2.task2() == Task.SEEDS_FROM_CHEST ? THIS_SEEDS : THIS_HOE;
            int howMany = this.goals2.task2() == Task.SEEDS_FROM_CHEST ? 16 : 1;
            ToTheChest.Result result = this.toChest.tick(world3, who, boxN -> HouseholdChests.takeFromBoxN(who, boxN, what, howMany));
            if (result == ToTheChest.Result.GO) {
                return;
            }
            if (result == ToTheChest.Result.NOT_STEPPED_TO) {
                this.noChestTo = world3.getGameTime() + 400L;
            }
            this.nextGoals(world3, who);
            return;
        }

        BlockPos p = this.goals2.where();
        if (Colonies.closed(world3, p) || !this.goalsCurrent(world3, who, this.goals2)) {
            this.nextGoals(world3, who);
            return;
        }

        Vec3 centerBlock = Vec3.atCenterOf(p);
        // Виноград на стебле и решётке висит выше ног: до грозди он тянется рукой от глаз, как игрок.
        Vec3 reachFrom = this.goals2.task2() == Task.PICK_GRAPES ? who.getEyePosition() : who.position();
        if (reachFrom.distanceToSqr(centerBlock) > TOOK_OUT) {
            this.parcel.toward(who, p, centerBlock, 1.5);
            if (this.parcel.hopeless()) {
                McFriend.LOGGER.info("Боря: до грядки {} не дойти, берусь за другую", p.toShortString());
                this.later.put(p.immutable(), world3.getGameTime() + LATER);
                who.stop();
                this.nextGoals(world3, who);
            }
            return;
        }

        who.stop();
        Gaze.eye3(who, centerBlock);
        if (!this.willSay && Remark.say2(who, Lines.FARMING, this)) {
            this.willSay = true;
        }

        if (this.wait > 0) {
            this.wait--;
            return;
        }

        if (this.goals2.task2() == Task.PICK_GRAPES) {
            if (!this.pickGrapes(world3, who, p)) {
                this.rejected.add(p.immutable());
                this.nextGoals(world3, who);
                return;
            }
        } else if (this.goals2.task2() == Task.PICK_TOMATO || this.goals2.task2() == Task.GATHER_WILD) {
            if (!this.harvestDelight(world3, who, this.goals2)) {
                this.rejected.add(p.immutable());
                this.nextGoals(world3, who);
                return;
            }
        } else {
            this.done(world3, who, this.goals2);
        }
        this.made++;
        this.onPrepPoints++;
        if (this.onPrepPoints >= 2) {
            this.onPrepPoints = 0;
            BranchPoints.earned2(who, OpenSkills.GARDEN, 1);
        }

        if (this.made >= this.limitBehindTimeN()) {
            BlockPos center = center(who);
            if (this.askedRun && center != null) {
                this.answerAsk(world3, who, center, true);
            }
            this.goals2 = null;
            return;
        }
        this.wait = this.pauseActions();
        this.nextGoals(world3, who);
    }

    @Override
    public void end(BoryaEntity who) {
        this.stopOwnWalk(who);
        if (who.level() instanceof ServerLevel world3) {
            this.toChest.closes2(world3);
            if (this.tomatoes > 0) {
                who.diary().write(world3.getGameTime(), "собрал помидоры", "Кусты оставил расти", "", this.tomatoes, "Farmer’s Delight");
            }
            if (this.grapes > 0) {
                who.diary().write(world3.getGameTime(), "собрал виноград", "Лозу оставил расти", "", this.grapes, "Let’s Do Vinery");
            }
            this.rejected.clear();
            int lvl = SkillTiers.tier(OpenSkills.GARDEN);
            long pause = Math.max(40L, 140L - lvl * 20L);
            if (BranchPerks.exists(OpenSkills.GARDEN, BranchPerks.HOE_IRON)) {
                pause = (long)(pause * 0.8);
            }
            if (BranchPerks.exists(OpenSkills.GARDEN, BranchPerks.HOE_MASTER)) {
                pause = (long)(pause * 0.75);
            }
            if (OpenSkills.opens(OpenSkills.BORYA, BoryaSkills.BED)) {
                pause = (long)(pause * 0.9);
            }
            this.trackTimeN = world3.getGameTime() + pause;
        }
        who.resetRequestWordBed();
        this.goals2 = null;
        this.parcel.reset();
    }

    @Override
    public boolean done(BoryaEntity who) {
        return this.goals2 == null;
    }

    // Где искать грядки: у спелой грядки, которую нашёл обход дома, иначе у игрока рядом или середины дома.
    private static BlockPos center(BoryaEntity who) {
        BlockPos focus = who.gardenFocus();
        return focus != null ? focus : HouseholdChests.center(who);
    }

    // Иначе он дойдёт до брошенной цели, а грядку, ставшую землёй, по дороге сломает. Чужую дорогу (приказ игрока,
    // бегство от огня) не трогает.
    private void stopOwnWalk(BoryaEntity who) {
        if (this.parcel.go2(who)) {
            who.stop();
        }
        this.toChest.stop(who);
    }

    private void nextGoals(ServerLevel world3, BoryaEntity who) {
        this.stopOwnWalk(who);
        BlockPos ts = center(who);
        this.goals2 = ts == null ? null : this.foundGoals(world3, who, ts, who.askedBed2());
        if (ts != null && this.goals2 == null && this.askedRun) {
            // По просьбе и ещё ничего не сделал (например, бросил недостижимую грядку) - отвечает почему.
            this.answerAsk(world3, who, ts, this.made > 0);
        }
        if (this.goals2 != null && (this.goals2.task2() == Task.SEEDS_FROM_CHEST || this.goals2.task2() == Task.HOE_FROM_CHEST)) {
            this.toChest.began2(who, this.goals2.where());
        }
        this.parcel.reset();
    }

    private static int searchRadius() {
        return 5 + SkillTiers.tier(OpenSkills.GARDEN);
    }

    private Goal foundGoals(ServerLevel world3, BoryaEntity who, BlockPos center, boolean ask) {
        long now2 = world3.getGameTime();
        this.later.values().removeIf(to -> now2 >= to);
        this.whyNot = "нечего";
        int r = searchRadius();
        boolean existsSeeds = HouseholdChests.existsInSack(who, THIS_SEEDS);
        boolean canDig2 = BranchPerks.exists(OpenSkills.GARDEN, BranchPerks.HOE_STONE);
        // Починка грядок (GardenRepair) вскапывает и без навыка «вскапывает землю»: только то, что уже было пашней.
        boolean existsHOE = HouseholdChests.existsInSack(who, THIS_HOE);
        GardenRepair.forgetResolved(world3);

        Goal delight = null;
        double delightDistance = Double.MAX_VALUE;
        BlockPos ripe = null;
        BlockPos FRUIT = null;
        BlockPos REEDS = null;
        BlockPos empty = null;
        BlockPos underHoe = null;
        BlockPos toRepair = null;

        double dRipe = Double.MAX_VALUE;
        double dFruit = Double.MAX_VALUE;
        double dReeds = Double.MAX_VALUE;
        double dEmpty = Double.MAX_VALUE;
        double dHOE = Double.MAX_VALUE;
        double dRepair = Double.MAX_VALUE;

        for (BlockPos toward : BlockPos.betweenClosed(
            center.getX() - r, center.getY() - 3, center.getZ() - r,
            center.getX() + r, center.getY() + 4, center.getZ() + r
        )) {
            if (!world3.isLoaded(toward) || Colonies.closed(world3, toward)) {
                continue;
            }
            BlockState st = world3.getBlockState(toward);
            double d = who.distanceToSqr(Vec3.atCenterOf(toward));

            if (d < delightDistance && !this.rejected.contains(toward) && !this.later.containsKey(toward)) {
                if (DelightModule.ripeTomato(st)) {
                    delight = new Goal(toward.immutable(), Task.PICK_TOMATO);
                    delightDistance = d;
                } else if (DelightModule.wild(st) && (!DelightModule.knifeRequired(st)
                        || HouseholdChests.existsInSack(who, DelightModule::knife))) {
                    delight = new Goal(toward.immutable(), Task.GATHER_WILD);
                    delightDistance = d;
                } else if (VineryModule.ripeGrapes(st)) {
                    delight = new Goal(toward.immutable(), Task.PICK_GRAPES);
                    delightDistance = d;
                }
            }

            if (st.is(Blocks.FARMLAND)) {
                BlockPos above = toward.above();
                if (this.later.containsKey(above)) {
                    continue;
                }

                BlockState up = world3.getBlockState(above);
                if (ripeHarvest(up) && d < dRipe) {
                    dRipe = d;
                    ripe = above.immutable();
                } else if (up.isAir() && d < dEmpty && (!existsSeeds || !plantableSeed(who, world3, above).isEmpty())) {
                    dEmpty = d;
                    empty = above.immutable();
                }
            } else if ((st.is(Blocks.MELON) || st.is(Blocks.PUMPKIN)) && nearbyStem(world3, toward) && d < dFruit
                && !this.later.containsKey(toward)) {
                dFruit = d;
                FRUIT = toward.immutable();
            } else if (st.is(Blocks.SUGAR_CANE) && world3.getBlockState(toward.below()).is(Blocks.SUGAR_CANE)) {
                BlockPos top = topReeds(world3, toward);
                double dv = who.distanceToSqr(Vec3.atCenterOf(top));
                if (dv < dReeds && !this.later.containsKey(top)) {
                    dReeds = dv;
                    REEDS = top;
                }
            } else if ((st.is(Blocks.DIRT) || st.is(Blocks.GRASS_BLOCK)) && world3.getBlockState(toward.above()).isAir()
                && !this.later.containsKey(toward)) {
                if (GardenRepair.restores(world3, toward)) {
                    if (d < dRepair) {
                        dRepair = d;
                        toRepair = toward.immutable();
                    }
                } else if (canDig2 && st.is(Blocks.DIRT) && d < dHOE && trampled(world3, toward)) {
                    dHOE = d;
                    underHoe = toward.immutable();
                }
            }
        }

        if (delight != null && delightDistance <= dRipe) return delight;
        if (ripe != null) {
            return new Goal(ripe, Task.WITH_TAKE);
        }
        if (FRUIT != null) {
            return new Goal(FRUIT, Task.FRUIT);
        }
        if (REEDS != null) {
            return new Goal(REEDS, Task.REEDS);
        }
        if (empty != null) {
            if (existsSeeds) {
                return new Goal(empty, Task.PLANTED);
            }
            if (world3.getGameTime() >= this.noChestTo) {
                BlockPos chest = HouseholdChests.foundChest(who, world3, THIS_SEEDS);
                if (chest != null) {
                    return new Goal(chest, Task.SEEDS_FROM_CHEST);
                }
                this.noChestTo = world3.getGameTime() + 400L;
            }
            this.whyNot = "нет семян";
        }
        if (toRepair != null) {
            Goal repair = this.tillOrHoe(world3, who, toRepair, existsHOE);
            if (repair != null) {
                return repair;
            }
            // На просьбу из колеса про мотыгу скажет farm_need, второй реплики не нужно.
            if (!existsHOE && !ask && HouseholdChests.playerNearby(who, 12.0) != null) {
                Remark.say2(who, Lines.GARDEN_REPAIR_HOE, this);
            }
        }
        if (underHoe != null) {
            Goal till = this.tillOrHoe(world3, who, underHoe, existsHOE);
            if (till != null) {
                return till;
            }
        }
        if ((toRepair != null || underHoe != null) && !"нет семян".equals(this.whyNot)) {
            this.whyNot = "нет мотыги";
        } else if ("нечего".equals(this.whyNot) && this.leftNearby(center, r)) {
            this.whyNot = "не дойти";
        }
        return null;
    }

    /** Есть ли рядом с серединой поиска клетки, брошенные на 5 минут как недостижимые. */
    private boolean leftNearby(BlockPos center, int r) {
        for (BlockPos left : this.later.keySet()) {
            if (Math.abs(left.getX() - center.getX()) <= r && Math.abs(left.getZ() - center.getZ()) <= r
                && left.getY() >= center.getY() - 3 && left.getY() <= center.getY() + 5) {
                return true;
            }
        }
        return false;
    }

    /**
     * Спелая грядка за радиусом поиска, но не дальше двух радиусов, на тех же высотах; null - такой нет. Сам он туда не
     * идёт: только говорит игроку подойти ближе. Зовётся один раз в конце просьбы.
     */
    private BlockPos ripeFurther(ServerLevel world3, BlockPos center) {
        int r = searchRadius();
        int far = r * 2;
        for (BlockPos toward : BlockPos.betweenClosed(
            center.getX() - far, center.getY() - 3, center.getZ() - far,
            center.getX() + far, center.getY() + 4, center.getZ() + far
        )) {
            boolean near = Math.abs(toward.getX() - center.getX()) <= r && Math.abs(toward.getZ() - center.getZ()) <= r;
            if (near || !world3.isLoaded(toward)) {
                continue;
            }
            BlockState st = world3.getBlockState(toward);
            if (DelightModule.ripeTomato(st) && !this.later.containsKey(toward)) {
                return toward.immutable();
            }
            BlockPos above = toward.above();
            if (st.is(Blocks.FARMLAND) && !this.later.containsKey(above) && ripeHarvest(world3.getBlockState(above))) {
                return above.immutable();
            }
        }
        return null;
    }

    private Goal tillOrHoe(ServerLevel world3, BoryaEntity who, BlockPos underHoe, boolean existsHOE) {
        if (existsHOE) {
            return new Goal(underHoe, Task.TILL);
        }
        if (world3.getGameTime() >= this.noChestTo) {
            BlockPos chest = HouseholdChests.foundChest(who, world3, THIS_HOE);
            if (chest != null) {
                return new Goal(chest, Task.HOE_FROM_CHEST);
            }
            this.noChestTo = world3.getGameTime() + 400L;
        }
        return null;
    }

    private void done(ServerLevel world3, BoryaEntity who, Goal ts) {
        BlockPos p = ts.where();
        BlockState st = world3.getBlockState(p);
        who.swing(InteractionHand.MAIN_HAND);

        switch (ts.task2()) {
            case WITH_TAKE -> {
                ItemStack TOOL = new ItemStack(Items.IRON_HOE);
                List<ItemStack> loot = Block.getDrops(st, world3, p, null, who, TOOL);
                // AUDIT-0013: урожай - только если блок правда сломан.
                if (!world3.destroyBlock(p, false, who)) {
                    return;
                }
                GardenRepair.harvested(world3, p.below(), st.getBlock());
                HouseholdChests.placedDrop(who, loot);
                world3.playSound(null, p, SoundEvents.CROP_BREAK, SoundSource.BLOCKS, 0.9F, 1.0F);
                world3.sendParticles(ParticleTypes.COMPOSTER, p.getX() + 0.5, p.getY() + 0.3, p.getZ() + 0.5, 6, 0.25, 0.2, 0.25, 0.02);
            }
            case FRUIT, REEDS -> {
                List<ItemStack> loot = Block.getDrops(st, world3, p, null, who, ItemStack.EMPTY);
                if (!world3.destroyBlock(p, false, who)) {
                    return;
                }
                HouseholdChests.placedDrop(who, loot);
                world3.sendParticles(ParticleTypes.HAPPY_VILLAGER, p.getX() + 0.5, p.getY() + 0.4, p.getZ() + 0.5, 5, 0.25, 0.2, 0.25, 0.02);
            }
            case PLANTED -> {
                // Копия: последнее семя после траты стало бы пустым, и возвращать было бы нечего.
                ItemStack seed = plantableSeed(who, world3, p).copyWithCount(1);
                if (seed.isEmpty()) {
                    return;
                }
                Block culture = SOWING.get(seed.getItem());
                if (culture == null) {
                    return;
                }
                boolean save = who.getRandom().nextDouble() < this.chanceNSaveItSeeds();
                if (!save && !HouseholdChests.spendConsumable(who, s -> s.is(seed.getItem()), 1)) {
                    return;
                }
                // AUDIT-0013: не посадилось - семя назад в мешок.
                if (!world3.setBlock(p, culture.defaultBlockState(), 3)) {
                    if (!save) {
                        HouseholdChests.placedThing(who, seed);
                    }
                    return;
                }
                GardenRepair.planted(world3, p.below());
                world3.playSound(null, p, SoundEvents.CROP_PLANTED, SoundSource.BLOCKS, 0.8F, 1.0F);
                world3.sendParticles(ParticleTypes.COMPOSTER, p.getX() + 0.5, p.getY() + 0.2, p.getZ() + 0.5, 4, 0.2, 0.1, 0.2, 0.02);
            }
            case TILL -> {
                if (!HouseholdChests.existsInSack(who, THIS_HOE)) {
                    return;
                }
                boolean restores = GardenRepair.restores(world3, p);
                // AUDIT-0013: мотыга тупится, только если грядка правда вскопана.
                if (!world3.setBlock(p, Blocks.FARMLAND.defaultBlockState(), 3)) {
                    return;
                }
                if (restores) {
                    GardenRepair.tilled(world3, p);
                    McFriend.LOGGER.info("Боря: восстановил грядку {}", p.toShortString());
                }
                HouseholdChests.wearTool(who, THIS_HOE);
                world3.playSound(null, p, SoundEvents.HOE_TILL, SoundSource.BLOCKS, 0.9F, 1.0F);
                world3.sendParticles(ParticleTypes.COMPOSTER, p.getX() + 0.5, p.getY() + 1.05, p.getZ() + 0.5, 5, 0.25, 0.1, 0.25, 0.02);
            }
            default -> {}
        }
    }

    private static ItemStack plantableSeed(BoryaEntity who, ServerLevel level, BlockPos pos) {
        // Сначала то, что на грядке росло, потом то, что растёт у соседей. Не известно ни то, ни другое или таких семян
        // нет - любые подходящие, иначе он никогда не засеет новое поле.
        Block before = GardenRepair.expectedCrop(level, pos.below());
        if (before != null) {
            ItemStack same = HouseholdChests.firstInSack(who,
                stack -> !stack.isEmpty() && SOWING.get(stack.getItem()) == before && SeasonalWork.canPlant(level, pos, before));
            if (!same.isEmpty()) {
                return same;
            }
        }
        return HouseholdChests.firstInSack(who, stack -> {
            if (stack.isEmpty()) return false;
            Block crop = SOWING.get(stack.getItem());
            return crop != null && SeasonalWork.canPlant(level, pos, crop);
        });
    }

    private boolean goalsCurrent(ServerLevel world3, BoryaEntity who, Goal ts) {
        BlockPos p = ts.where();
        if (!world3.isLoaded(p)) {
            return false;
        }
        BlockState st = world3.getBlockState(p);
        return switch (ts.task2()) {
            case PICK_TOMATO -> DelightModule.ripeTomato(st);
            case GATHER_WILD -> DelightModule.wild(st);
            case PICK_GRAPES -> VineryModule.ripeGrapes(st);
            case WITH_TAKE -> world3.getBlockState(p.below()).is(Blocks.FARMLAND) && ripeHarvest(st);
            case FRUIT -> (st.is(Blocks.MELON) || st.is(Blocks.PUMPKIN)) && nearbyStem(world3, p);
            case REEDS -> st.is(Blocks.SUGAR_CANE) && world3.getBlockState(p.below()).is(Blocks.SUGAR_CANE);
            case PLANTED -> world3.getBlockState(p.below()).is(Blocks.FARMLAND)
                && st.isAir()
                && !plantableSeed(who, world3, p).isEmpty();
            case TILL -> (st.is(Blocks.DIRT) || st.is(Blocks.GRASS_BLOCK))
                && world3.getBlockState(p.above()).isAir()
                && HouseholdChests.existsInSack(who, THIS_HOE);
            default -> false;
        };
    }

    private boolean harvestDelight(ServerLevel level, BoryaEntity who, Goal goal) {
        BlockPos pos = goal.where();
        BlockState before = level.getBlockState(pos);
        ItemStack knife = goal.task2() == Task.GATHER_WILD && DelightModule.knifeRequired(before)
            ? HouseholdChests.firstInSack(who, DelightModule::knife) : ItemStack.EMPTY;
        if (goal.task2() == Task.GATHER_WILD && DelightModule.knifeRequired(before) && knife.isEmpty()) return false;
        if (goal.task2() == Task.PICK_TOMATO && this.tomatoes == 0) {
            DelightModule.say(who, "delight_tomato_ready");
        }
        var bounds = new net.minecraft.world.phys.AABB(pos).inflate(1.0);
        var existingDrops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, bounds);
        if (!DelightModule.act(who, level, pos, knife) || level.getBlockState(pos) == before) return false;
        int gathered = 0;
        var home = who.home().home();
        var owner = goal.task2() == Task.GATHER_WILD && home != null && home.whose() != null
            ? level.getPlayerByUUID(home.whose()) : null;
        boolean delivered = false;
        for (var drop : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, bounds)) {
            if (existingDrops.contains(drop)) continue;
            gathered += drop.getItem().getCount();
            ItemStack collected = drop.getItem().copy();
            if (owner != null && !owner.isSpectator() && owner.distanceToSqr(who) <= 16) {
                int count = collected.getCount();
                owner.getInventory().add(collected);
                delivered |= collected.getCount() < count;
            }
            HouseholdChests.placedThing(who, collected);
            drop.discard();
        }
        who.swing(InteractionHand.MAIN_HAND);
        if (goal.task2() == Task.PICK_TOMATO) {
            this.tomatoes += gathered;
            DelightModule.say(who, "delight_tomatoes");
        } else {
            who.diary().write(level.getGameTime(), "собрал дикое растение", "", before.getBlock().getName().getString(), gathered,
                "Farmer’s Delight");
            if (delivered) {
                DelightModule.say(who, "delight_delivered");
            } else {
                String kind = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(before.getBlock()).getPath();
                DelightModule.say(who, switch (kind) {
                    case "wild_rice" -> "delight_rice";
                    case "wild_onions" -> "delight_onion";
                    default -> "delight_wild";
                });
            }
        }
        return true;
    }

    // Виноград Vinery обирает сам блок (VineryModule.pick: его use пустой рукой): мод роняет гроздь и сбрасывает
    // возраст, куст или лоза остаются - сажать заново нечего. Боря подбирает только то, что выпало от этого.
    private boolean pickGrapes(ServerLevel level, BoryaEntity who, BlockPos pos) {
        BlockState before = level.getBlockState(pos);
        var bounds = new net.minecraft.world.phys.AABB(pos).inflate(1.0);
        var existingDrops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, bounds);
        if (!VineryModule.pick(who, level, pos) || level.getBlockState(pos) == before) return false;
        if (this.grapes == 0) {
            VineryModule.say(who, "vinery_grapes");
        }
        for (var drop : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, bounds)) {
            if (existingDrops.contains(drop) || !drop.isAlive()) continue;
            this.grapes += drop.getItem().getCount();
            HouseholdChests.placedThing(who, drop.getItem().copy());
            drop.discard();
        }
        who.swing(InteractionHand.MAIN_HAND);
        return true;
    }

    /**
     * Просьба кончилась: рядом дела нет или он сделал своё за раз. Спелое чуть дальше - зовёт подойти к нему; иначе
     * говорит причину, только если ничего не сделал. «Не дойти» важнее: подойти ближе там не поможет. У грядки от обхода
     * дома (gardenFocus) он ищет не у игрока, поэтому и не зовёт.
     */
    private void answerAsk(ServerLevel world3, BoryaEntity who, BlockPos center, boolean worked) {
        boolean noWay = !worked && "не дойти".equals(this.whyNot);
        BlockPos further = noWay || who.gardenFocus() != null ? null : this.ripeFurther(world3, center);
        if (further != null) {
            this.whyNot = "спелое дальше";
            McFriend.LOGGER.info("Боря: грядки — спелое дальше, чем ищу (радиус {}): {}", searchRadius(), further.toShortString());
        } else if (worked) {
            return;
        }
        this.sayNotGrip(who);
    }

    /**
     * Ответ на просьбу из колеса, когда дела нет, с причиной из последнего foundGoals: нет семян, нет мотыги, не дойти
     * или нечего, либо «спелое дальше» из answerAsk. Говорится только на просьбу и всегда, мимо минутной паузы и общей
     * паузы реплики (30 минут); сами по себе грядки об этом молчат.
     */
    private void sayNotGrip(BoryaEntity who) {
        who.said().forgets(Lines.FARMING_NO);
        // Игрок только что попросил из колеса, он рядом и ждёт ответа: фраза не ждёт, пока Боря его увидит.
        Remark.askedReply(who, Lines.FARMING_NO, this, Set.of(this.whyNot));
    }

    private static boolean ripeHarvest(BlockState st) {
        if (DelightModule.tomato(st) || st.is(NEVER_HARVEST)) return false;
        if (st.getBlock() instanceof CropBlock crop) {
            return crop.isMaxAge(st);
        }
        // Факелоцвет дорастает до обычного цветка, а не до последнего возраста CropBlock.
        if (st.is(Blocks.TORCHFLOWER)) {
            return true;
        }
        return st.is(Blocks.PITCHER_CROP) && st.getValue(PitcherCropBlock.AGE) >= 4;
    }

    private static boolean nearbyStem(ServerLevel world3, BlockPos p) {
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockState s = world3.getBlockState(p.relative(dir));
            if (s.getBlock() instanceof AttachedStemBlock) {
                return true;
            }
        }
        return false;
    }

    private static BlockPos topReeds(ServerLevel world3, BlockPos startN) {
        BlockPos top = startN;
        while (top.getY() < world3.getMaxBuildHeight() - 1 && world3.getBlockState(top.above()).is(Blocks.SUGAR_CANE)) {
            top = top.above();
        }
        return top.immutable();
    }

    // Вытоптанная дыра в грядке: простая земля (не трава), а вокруг не меньше 3 пашен. Новые грядки он не копает -
    // ряд кладёт игрок, так грядки не ползут на газон и тропинки. По мотивам Velcheor137/borya_ai cb59fc1
    // (Farming.trampled, код DoNila).
    private static boolean trampled(ServerLevel world3, BlockPos toward) {
        int around = 0;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos next = toward.relative(side);
            if (world3.isLoaded(next) && world3.getBlockState(next).is(Blocks.FARMLAND)) {
                around++;
            }
        }
        return around >= 3;
    }

    private int limitBehindTimeN() {
        return 3 + SkillTiers.tier(OpenSkills.GARDEN);
    }

    private int pauseActions() {
        if (BranchPerks.exists(OpenSkills.GARDEN, BranchPerks.HOE_MASTER)) {
            return 2;
        }
        if (BranchPerks.exists(OpenSkills.GARDEN, BranchPerks.HOE_IRON)) {
            return 4;
        }
        return 6;
    }

    private double chanceNSaveItSeeds() {
        if (BranchPerks.exists(OpenSkills.GARDEN, BranchPerks.HOE_MASTER)) {
            return 0.50;
        }
        if (BranchPerks.exists(OpenSkills.GARDEN, BranchPerks.HOE_DIAMOND)) {
            return 0.30;
        }
        return 0.0;
    }
}
