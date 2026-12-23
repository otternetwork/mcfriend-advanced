package net.donila.friend.task;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.donila.friend.McFriend;
import net.donila.friend.box.Box;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.skills.BoryaSkills;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.Remark;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

/**
 * Навык «Рыбалка»: днём, когда нет дел и опасности, с удочкой в мешке Боря идёт на берег ближайшей открытой воды
 * (пруд от 3 на 3 под открытым небом) у игрока или у дома, берёт удочку в руку и ловит: заброс, поплавок виден
 * частицами на воде (настоящий FishingHook без игрока-владельца сам пропадает), поклёвка через 10-30 с, улов - из
 * ванильной таблицы рыбалки (без сокровищ: они только для настоящего поплавка в открытой воде). Каждый улов тратит
 * прочность удочки, улов идёт в мешок (не влез - падает рядом). За раз не больше трёх уловов, потом отдых 5-8 минут.
 *
 * <p>По мотивам Serj-Kir/mcfriend-remake task/Рыбалка.java и MrGlany/myfriend-Borya-reborn task/Рыбалка.java (автор
 * мода - DoNila).
 */
public final class Fishing implements Task {
    static final int RANK = 1;
    static final int SEARCH = 12;
    static final int WATER_CHECKED = 24;
    static final int WILL_REACH = 1200;
    static final int SESSION = 2400;
    static final int CATCHES = 3;
    static final int BITE_LEAST = 200;
    static final int BITE_SPREAD = 400;
    static final int REST = 6000;
    static final int REST_SPREAD = 3600;
    static final int NOTHING_AGAIN = 1200;
    static final int CAST_PAUSE = 10;
    static final int REEL_PAUSE = 8;
    /** «Богатый улов»: с такой вероятностью к рыбе ещё одна. */
    static final float RICH = 0.35F;
    private Fishing.Step step2 = Fishing.Step.GO;
    private BlockPos water;
    private BlockPos shore;
    private long restTo;
    private long stepWith;
    private long began;
    private long biteAt;
    private int caught;
    private int notLeftPlace;
    private boolean holdsRod;
    private boolean said;
    private boolean ended;
    private final Parcel parcel = new Parcel();

    @Override
    public String name() {
        return "ловит рыбу";
    }

    @Override
    public String doing() {
        return switch (this.step2) {
            case GO -> "идёт к воде";
            case CAST -> "закидывает удочку";
            case WAIT -> "ждёт поклёвку";
            case BITE -> "тянет рыбу";
        };
    }

    @Override
    public int rank() {
        return RANK;
    }

    /**
     * Навык «Рыбалка» (узел {@code fishing} второй страницы ветки «Боря»). Ключи - те же, что у
     * {@code BoryaSkills.FISHING}/{@code RICH_CATCH} в 1.20.1: в 1.21.1 сами узлы приходят с портом feat/skills-combat,
     * до него навык не выучить, и Боря не рыбачит.
     */
    static final String FISHING = "fishing";
    static final String RICH_CATCH = "rich_catch";

    static boolean skill() {
        return BoryaSkills.learned(FISHING);
    }

    static boolean rod(ItemStack s) {
        return !s.isEmpty() && s.getItem() instanceof FishingRodItem;
    }

    @Override
    public boolean claims(BoryaEntity who) {
        if (!skill() || !(who.level() instanceof ServerLevel world3)) {
            return false;
        }

        long now2 = world3.getGameTime();
        if (now2 < this.restTo || !world3.isDay() || world3.isThundering() || !HouseholdChests.mayWork(who) || who.enemy().alert()) {
            return false;
        }

        if (!rod(who.getMainHandItem()) && !Box.has(who.bag(), Fishing::rod) || BagRoom.of(who.bag(), new ItemStack(Items.COD)) <= 0) {
            return false;
        }

        BlockPos center = HouseholdChests.center(who);
        if (center == null) {
            return false;
        }

        if (!this.spot(world3, who, center)) {
            this.restTo = now2 + NOTHING_AGAIN;
            return false;
        }

        return true;
    }

    // Открытая вода: источник воды под открытым небом, над ним пусто, вокруг 3 на 3 тоже вода.
    private static boolean openWater(ServerLevel world3, BlockPos p) {
        FluidState here = world3.getFluidState(p);
        if (!here.is(FluidTags.WATER) || !here.isSource()) {
            return false;
        }

        BlockPos above = p.above();
        if (!world3.getFluidState(above).isEmpty() || !world3.getBlockState(above).getCollisionShape(world3, above).isEmpty() || !world3.canSeeSky(above)) {
            return false;
        }

        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!world3.getFluidState(p.offset(dx, 0, dz)).is(FluidTags.WATER)) {
                    return false;
                }
            }
        }

        return true;
    }

    // Берег: сухое место, где Боря встанет, в 2-4 блоках от поплавка, примерно на уровне воды.
    private static BlockPos shore(ServerLevel world3, BoryaEntity who, BlockPos water) {
        BlockPos best = null;
        double nearest = Double.MAX_VALUE;

        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                double far = Math.hypot(dx, dz);
                if (far < 2.0 || far > 4.5 || !world3.isLoaded(water.offset(dx, 0, dz))) {
                    continue;
                }

                BlockPos feet = Spots.ground(world3, water.getX() + dx, water.getZ() + dz, water.getY() + 1, 1, 1, who.getBbHeight());
                if (feet == null || !world3.getFluidState(feet).isEmpty() || !world3.getFluidState(feet.below()).isEmpty()) {
                    continue;
                }

                double d = far * 4.0 + Math.sqrt(feet.distToCenterSqr(who.position())) * 0.1;
                if (d < nearest) {
                    nearest = d;
                    best = feet.immutable();
                }
            }
        }

        return best;
    }

    private boolean spot(ServerLevel world3, BoryaEntity who, BlockPos center) {
        List<BlockPos> waters = new ArrayList<>();

        for (BlockPos p : BlockPos.betweenClosed(center.offset(-SEARCH, -4, -SEARCH), center.offset(SEARCH, 2, SEARCH))) {
            if (world3.isLoaded(p) && openWater(world3, p)) {
                waters.add(p.immutable());
            }
        }

        waters.sort(Comparator.comparingDouble(p -> p.distSqr(center)));
        for (int i = 0; i < waters.size() && i < WATER_CHECKED; i++) {
            BlockPos standsAt = shore(world3, who, waters.get(i));
            if (standsAt != null) {
                this.water = waters.get(i);
                this.shore = standsAt;
                return true;
            }
        }

        return false;
    }

    @Override
    public void begin(BoryaEntity who) {
        long now2 = who.level().getGameTime();
        this.step2 = Fishing.Step.GO;
        this.stepWith = now2;
        this.began = now2;
        this.caught = 0;
        this.notLeftPlace = 0;
        this.holdsRod = false;
        this.said = false;
        this.ended = false;
        this.parcel.reset();
        McFriend.LOGGER.info("Боря: рыбалка — иду на берег {}, вода {}", this.shore.toShortString(), this.water.toShortString());
    }

    @Override
    public void tick(BoryaEntity who) {
        if (!(who.level() instanceof ServerLevel world3) || this.ended || who.answer3()) {
            return;
        }

        long now2 = world3.getGameTime();
        Vec3 bobber = new Vec3(this.water.getX() + 0.5, this.water.getY() + 0.9, this.water.getZ() + 0.5);
        if (!world3.getFluidState(this.water).is(FluidTags.WATER)) {
            this.end2("воды нет");
            return;
        }

        if (this.step2 != Fishing.Step.GO && !rod(who.getMainHandItem())) {
            this.end2("удочки в руке нет");
            return;
        }

        switch (this.step2) {
            case GO:
                if (this.arrived(who)) {
                    if (this.parcel.go2(who)) {
                        who.stop();
                    }

                    if (!this.takeRod(who)) {
                        this.end2("удочку взять не вышло");
                        return;
                    }

                    this.step2 = Fishing.Step.CAST;
                    this.stepWith = now2;
                } else if (now2 - this.stepWith > WILL_REACH || this.notLeftPlace >= 3) {
                    this.end2("до берега не дошёл");
                } else {
                    Vec3 goals2 = Vec3.atBottomCenterOf(this.shore);
                    if (this.parcel.timeTo(who, goals2, 1.0) && !this.parcel.toward(who, this.shore, goals2, 1.0)) {
                        this.notLeftPlace++;
                    }
                }
                break;
            case CAST:
                Gaze.eye3(who, bobber);
                if (now2 - this.stepWith >= CAST_PAUSE) {
                    this.cast(who, world3, bobber, now2);
                }
                break;
            case WAIT:
                Gaze.eye3(who, bobber);
                if ((now2 - this.stepWith) % 10 == 0) {
                    world3.sendParticles(ParticleTypes.FISHING, bobber.x, bobber.y, bobber.z, 1, 0.05, 0.0, 0.05, 0.0);
                }

                // Рыба подходит: дорожка пузырьков к поплавку за 2 с до поклёвки.
                long left = this.biteAt - now2;
                if (left > 0 && left <= 40 && left % 4 == 0) {
                    double away = left / 16.0;
                    world3.sendParticles(ParticleTypes.BUBBLE, bobber.x + away, bobber.y - 0.1, bobber.z + away * 0.5, 2, 0.05, 0.0, 0.05, 0.0);
                }

                if (now2 >= this.biteAt) {
                    world3.playSound(null, bobber.x, bobber.y, bobber.z, SoundEvents.FISHING_BOBBER_SPLASH, SoundSource.NEUTRAL, 0.25F, 1.0F);
                    world3.sendParticles(ParticleTypes.SPLASH, bobber.x, bobber.y, bobber.z, 8, 0.15, 0.0, 0.15, 0.0);
                    world3.sendParticles(ParticleTypes.BUBBLE, bobber.x, bobber.y - 0.2, bobber.z, 6, 0.15, 0.05, 0.15, 0.0);
                    this.step2 = Fishing.Step.BITE;
                    this.stepWith = now2;
                }
                break;
            case BITE:
                Gaze.eye3(who, bobber);
                if (now2 - this.stepWith >= REEL_PAUSE) {
                    this.reel(who, world3, bobber, now2);
                }
        }
    }

    private boolean arrived(BoryaEntity who) {
        double dx = who.getX() - (this.shore.getX() + 0.5);
        double dz = who.getZ() - (this.shore.getZ() + 0.5);
        return Math.hypot(dx, dz) <= 1.2 && Math.abs(who.getY() - this.shore.getY()) < 1.5;
    }

    // Удочку - из мешка в руку: та же клетка мешка принимает то, что было в руке (как WalkerEntity берёт инструмент).
    // Рука - настоящая клетка Бори, сохраняется с ним: удочка не пропадёт, даже если мир закроют посреди рыбалки.
    private boolean takeRod(BoryaEntity who) {
        if (rod(who.getMainHandItem())) {
            return true;
        }

        Container bag = who.bag();
        for (int slot = 0; slot < bag.getContainerSize(); slot++) {
            ItemStack s = bag.getItem(slot);
            if (rod(s) && s.getCount() == 1) {
                ItemStack held = who.getMainHandItem();
                bag.setItem(slot, held);
                who.setItemInHand(InteractionHand.MAIN_HAND, s);
                who.setDropChance(EquipmentSlot.MAINHAND, 2.0F);
                bag.setChanged();
                this.holdsRod = true;
                return true;
            }
        }

        return false;
    }

    private void putRodBack(BoryaEntity who) {
        ItemStack hand = who.getMainHandItem();
        if (!this.holdsRod || !rod(hand)) {
            return;
        }

        who.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        ItemStack remainder = who.stow(hand);
        if (!remainder.isEmpty()) {
            // Мешок полон - удочка остаётся в руке.
            who.setItemInHand(InteractionHand.MAIN_HAND, remainder);
            who.setDropChance(EquipmentSlot.MAINHAND, 2.0F);
        }

        this.holdsRod = false;
    }

    private void cast(BoryaEntity who, ServerLevel world3, Vec3 bobber, long now2) {
        who.swing(InteractionHand.MAIN_HAND);
        world3.playSound(null, who.getX(), who.getY(), who.getZ(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.NEUTRAL, 0.5F, 0.4F / (who.getRandom().nextFloat() * 0.4F + 0.8F));
        world3.sendParticles(ParticleTypes.SPLASH, bobber.x, bobber.y, bobber.z, 4, 0.1, 0.0, 0.1, 0.0);
        // «Приманка»: в 1.21.1 - секунды сокращения ожидания (5 с за уровень), как у FishingHook.
        int lure = (int)(EnchantmentHelper.getFishingTimeReduction(world3, who.getMainHandItem(), who) * 20.0F);
        this.biteAt = now2 + Math.max(60, BITE_LEAST + who.getRandom().nextInt(BITE_SPREAD + 1) - lure);
        this.step2 = Fishing.Step.WAIT;
        this.stepWith = now2;
        if (!this.said) {
            this.said = true;
            Remark.say2(who, Lines.FISHING_GO, this);
        }
    }

    private void reel(BoryaEntity who, ServerLevel world3, Vec3 bobber, long now2) {
        ItemStack rod = who.getMainHandItem();
        LootParams params = new LootParams.Builder(world3)
            .withParameter(LootContextParams.ORIGIN, bobber)
            .withParameter(LootContextParams.TOOL, rod)
            .withParameter(LootContextParams.THIS_ENTITY, who)
            .withLuck(EnchantmentHelper.getFishingLuckBonus(world3, rod, who))
            .create(LootContextParamSets.FISHING);
        List<ItemStack> catch2 = world3.getServer().reloadableRegistries().getLootTable(BuiltInLootTables.FISHING).getRandomItems(params);
        who.swing(InteractionHand.MAIN_HAND);
        world3.playSound(null, who.getX(), who.getY(), who.getZ(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.NEUTRAL, 1.0F, 0.4F / (who.getRandom().nextFloat() * 0.4F + 0.8F));
        world3.sendParticles(ParticleTypes.SPLASH, bobber.x, bobber.y, bobber.z, 6, 0.15, 0.0, 0.15, 0.0);

        // «Богатый улов»: иногда к пойманной рыбе ещё одна такая же (мусор не удваивается).
        if (skill() && BoryaSkills.learned(RICH_CATCH) && who.getRandom().nextFloat() < RICH) {
            ItemStack fish = catch2.stream().filter(s -> s.is(ItemTags.FISHES)).findFirst().orElse(ItemStack.EMPTY);
            if (!fish.isEmpty()) {
                McFriend.LOGGER.info("Боря: рыбалка — богатый улов, ещё 1 × {}", fish.getItem());
                catch2.add(fish.copyWithCount(1));
            }
        }

        for (ItemStack s : catch2) {
            McFriend.LOGGER.info("Боря: рыбалка — поймал {} × {}", s.getCount(), s.getItem());
            ItemStack remainder = who.stow(s);
            if (!remainder.isEmpty()) {
                who.spawnAtLocation(remainder);
            }
        }

        this.caught++;
        rod.hurtAndBreak(1, who, EquipmentSlot.MAINHAND);
        if (!rod(who.getMainHandItem())) {
            this.end2("удочка сломалась");
        } else if (this.caught >= CATCHES || now2 - this.began > SESSION || !world3.isDay()) {
            this.end2("");
        } else if (BagRoom.of(who.bag(), new ItemStack(Items.COD)) <= 0) {
            this.end2("мешок полон");
        } else {
            this.step2 = Fishing.Step.CAST;
            this.stepWith = now2;
        }
    }

    private void end2(String whySo) {
        this.ended = true;
        if (!whySo.isEmpty()) {
            McFriend.LOGGER.info("Боря: рыбалка — {}", whySo);
        }
    }

    @Override
    public boolean done(BoryaEntity who) {
        return this.ended;
    }

    @Override
    public void end(BoryaEntity who) {
        if (this.parcel.go2(who)) {
            who.stop();
        }

        if (this.water != null) {
            Gaze.release2(who, new Vec3(this.water.getX() + 0.5, this.water.getY() + 0.9, this.water.getZ() + 0.5));
        }

        this.putRodBack(who);
        this.parcel.reset();
        this.restTo = who.level().getGameTime() + REST + who.getRandom().nextInt(REST_SPREAD + 1);
        McFriend.LOGGER.info("Боря: рыбалка — кончил, уловов {}", this.caught);
        this.ended = true;
    }

    private enum Step {
        GO,
        CAST,
        WAIT,
        BITE;
    }
}
