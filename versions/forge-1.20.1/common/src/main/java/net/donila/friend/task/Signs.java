package net.donila.friend.task;

import java.util.List;
import net.donila.friend.McFriend;
import net.donila.friend.drop.Toss;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.home.HomeMemory;
import net.donila.friend.skills.BoryaSkills;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.RotationSegment;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * «Ушёл за дровами. Скоро вернусь»: записка на табличке у двери дома, когда Боря уходит по своему делу (шахта,
 * руда, ягоды, саженцы, дрова, рыбалка), а сказать некому - игроков в {@link #ALONE} блоках нет.
 *
 * <p>Записка живёт, пока она правда: Боря её убирает, когда вернулся к ней (в {@link #BACK} блоках, а дело уже не
 * то), когда дело кончилось или его прервали ({@link #GONE} тиков без этого дела), когда он без сознания, пропал из
 * мира (погиб, ушёл навсегда, его унесли), его перенесли (телепорт, другой мир, «вернуть Борю»), через
 * {@link #LIMIT} тиков в любом случае и после загрузки (перезапуск, переход между мирами) - начатое дело тогда уже
 * не то. Где она стоит, помнит в NBT ({@code Sign}), поэтому убирает её и после перезапуска, при надобности загрузив
 * её кусок. Убирает только свою: табличку из дуба, вощёную, с его подписью; чужую не трогает и забывает.
 *
 * <p>Ставит только в пустую клетку (воздух, над ней воздух, под ней опора, под открытым небом) у двери в
 * {@link #BY_DOOR} блоках от себя и не дальше {@link #HOME} блоков от дома (дома нет - не ставит); не в земле колонии, куда
 * ему нельзя ({@link Colonies#closed}), и не у точки появления под защитой сервера. Табличка - из его мешка: готовая
 * табличка или {@link #PLANKS} доски (не те, что нужны нынешнему делу); убранную рядом с собой табличку кладёт
 * обратно в мешок. Текст переводится у каждого игрока его клиентом.
 *
 * <p>Только 1.20.1. По мотивам Velcheor137/borya_ai 7de6292 {@code life/Signs}.
 */
public final class Signs {
    static final int OFTEN = 20;
    static final double ALONE = 24.0;
    static final double HOME = 24.0;
    static final int BY_DOOR = 6;
    static final double BACK = 8.0;
    static final int PLANKS = 2;
    /** Дела нет столько тиков подряд - записка неправда. */
    static final long GONE = 600L;
    /** Вернулся раньше - записку только поставил, не убирает сразу. */
    static final long FRESH = 200L;
    static final long LIMIT = 24000L;
    /** За 20 тиков пешком столько не пройти: его перенесли. */
    static final double JUMP = 32.0;
    /** После снятой записки новую - не раньше. */
    static final long AGAIN = 1200L;
    static final String SAVED = "Sign";
    static final String SIGNED = "mcfriend.sign.borya";
    private BlockPos sign;
    private ResourceKey<Level> world;
    private String goal = "";
    private long since;
    private long goneSince = -1L;
    private boolean stale;
    private long notBefore;
    private Vec3 lastWhere;
    private ResourceKey<Level> lastWorld;

    /** Ключ первой строки записки по нынешнему делу; пусто - не своё дело или не уходит. */
    static String goal(BoryaEntity who) {
        Task task = who.tasks().current();
        if (task instanceof HimselfIntoMine) {
            return "mcfriend.sign.mine";
        } else if (task instanceof Mines) {
            return "mcfriend.sign.ore";
        } else if (task instanceof Berries) {
            return "mcfriend.sign.berries";
        } else if (task instanceof ForSaplings) {
            return "mcfriend.sign.saplings";
        } else if (task instanceof Wood) {
            return "mcfriend.sign.wood";
        } else if (task instanceof Fishing) {
            return "mcfriend.sign.fish";
        }

        return "";
    }

    void tick(BoryaEntity who, ServerLevel level) {
        if (who.tickCount % OFTEN != 0) {
            return;
        }

        if (this.sign != null) {
            String why = this.outdated(who, level);
            if (why != null) {
                this.take(who, why);
            }
        } else {
            this.place(who, level);
        }

        this.lastWhere = who.position();
        this.lastWorld = level.dimension();
    }

    /** Почему записка уже неправда; null - ещё правда. */
    private String outdated(BoryaEntity who, ServerLevel level) {
        long now = level.getGameTime();
        if (this.stale) {
            return "после загрузки";
        } else if (who.perished() || who.inFaint()) {
            return "без сознания";
        } else if (!level.dimension().equals(this.world)) {
            return "в другом мире";
        } else if (this.lastWhere != null && level.dimension().equals(this.lastWorld) && this.lastWhere.distanceTo(who.position()) > JUMP) {
            return "его перенесли";
        } else if (now - this.since > LIMIT || now < this.since) {
            return "стоит слишком долго";
        }

        if (this.goal.equals(goal(who))) {
            this.goneSince = -1L;
            return null;
        }

        if (this.goneSince < 0L) {
            this.goneSince = now;
        }

        if (now - this.since >= FRESH && this.sign.closerToCenterThan(who.position(), BACK)) {
            return "вернулся";
        }

        return now - this.goneSince >= GONE ? "дело кончилось" : null;
    }

    /** Боря пропал из мира (погиб, ушёл навсегда, его унесли): записка больше не правда. */
    void removed(BoryaEntity who) {
        if (this.sign != null) {
            this.take(who, "Боря пропал");
        }
    }

    /** Убрать свою записку там, где она стоит (кусок при надобности загружается); чужую табличку не трогать. */
    private void take(BoryaEntity who, String why) {
        MinecraftServer server = who.level().getServer();
        ServerLevel there = server == null || this.world == null ? null : server.getLevel(this.world);
        BlockPos at = this.sign;
        this.sign = null;
        this.stale = false;
        this.goneSince = -1L;
        this.notBefore = who.level().getGameTime() + AGAIN;
        if (there == null) {
            return;
        }

        if (!there.isLoaded(at)) {
            there.getChunk(at.getX() >> 4, at.getZ() >> 4);
        }

        if (!ours(there, at)) {
            McFriend.LOGGER.info("Боря: записки у {} нет или она уже не его - не трогаю ({})", at.toShortString(), why);
            return;
        }

        there.removeBlock(at, false);
        boolean near = who.level() == there && !who.isRemoved() && at.closerToCenterThan(who.position(), BACK);
        if (near) {
            who.swing(InteractionHand.MAIN_HAND);
            ItemStack left = who.stow(new ItemStack(Items.OAK_SIGN));
            if (!left.isEmpty()) {
                McFriend.LOGGER.info("Боря: табличку некуда положить - мешок полон");
            }
        }

        McFriend.LOGGER.info("Боря: убрал записку у {} - {}", at.toShortString(), why);
    }

    private static boolean ours(ServerLevel level, BlockPos at) {
        if (!level.getBlockState(at).is(Blocks.OAK_SIGN) || !(level.getBlockEntity(at) instanceof SignBlockEntity board) || !board.isWaxed()) {
            return false;
        }

        Component signed = board.getFrontText().getMessage(3, false);
        return signed.getContents() instanceof TranslatableContents text && SIGNED.equals(text.getKey());
    }

    private void place(BoryaEntity who, ServerLevel level) {
        long now = level.getGameTime();
        String goalNow = goal(who);
        HomeMemory.Home home = who.home().home();
        if (now < this.notBefore || goalNow.isEmpty() || home == null || !OtherWorld.top(level) || who.perished() || who.inFaint()
            || Math.hypot(home.x() - who.getX(), home.z() - who.getZ()) > HOME || HouseholdChests.playerNearby(who, ALONE) != null) {
            return;
        }

        BlockPos spot = spot(level, who.blockPosition());
        if (spot == null || !this.spend(who)) {
            return;
        }

        float turn = (float)Math.toDegrees(Math.atan2(-(who.getX() - spot.getX() - 0.5), who.getZ() - spot.getZ() - 0.5));
        BlockState state = Blocks.OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, RotationSegment.convertToSegment(turn));
        level.setBlock(spot, state, 3);
        if (!(level.getBlockEntity(spot) instanceof SignBlockEntity board)) {
            level.removeBlock(spot, false);
            who.stow(new ItemStack(Items.OAK_SIGN));
            return;
        }

        String second = level.getServer().overworld().getDayTime() / 24000L % 2L == 0L ?"mcfriend.sign.no_fish" : "mcfriend.sign.back_soon";
        SignText text = new SignText()
            .setMessage(0, Component.translatable(goalNow))
            .setMessage(1, Component.translatable(second))
            .setMessage(3, Component.translatable(SIGNED));
        board.setText(text, true);
        board.setWaxed(true);
        board.setChanged();
        level.sendBlockUpdated(spot, state, state, 3);
        level.playSound(null, spot, state.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 1.0F, 0.8F);
        level.gameEvent(who, GameEvent.BLOCK_PLACE, spot);
        who.swing(InteractionHand.MAIN_HAND);
        this.sign = spot.immutable();
        this.world = level.dimension();
        this.goal = goalNow;
        this.since = now;
        this.goneSince = -1L;
        this.stale = false;
        McFriend.LOGGER.info("Боря: оставил записку у двери {} - {}", spot.toShortString(), goalNow);
    }

    /** Готовая табличка из мешка или {@link #PLANKS} доски одного вида, не нужные нынешнему делу. */
    private boolean spend(BoryaEntity who) {
        Container bag = who.bag();
        if (!Toss.take(bag, new ItemStack(Items.OAK_SIGN), 1).isEmpty()) {
            return true;
        }

        Task task = who.tasks().current();
        int slots = Math.min(BoryaSkills.bagSlots(), bag.getContainerSize());
        for (int slot = 0; slot < slots; slot++) {
            ItemStack stack = bag.getItem(slot);
            if (stack.is(ItemTags.PLANKS) && stack.getCount() >= PLANKS && (task == null || !task.reserves(who, stack))) {
                stack.shrink(PLANKS);
                if (stack.isEmpty()) {
                    bag.setItem(slot, ItemStack.EMPTY);
                }

                bag.setChanged();
                return true;
            }
        }

        return false;
    }

    /** Клетка у двери рядом с Борей: снаружи (небо видно), пустая, с опорой, где ему можно ставить. */
    private static BlockPos spot(ServerLevel level, BlockPos from) {
        for (BlockPos near : BlockPos.betweenClosed(from.offset(-BY_DOOR, -2, -BY_DOOR), from.offset(BY_DOOR, 2, BY_DOOR))) {
            BlockState door = level.getBlockState(near);
            if (!(door.getBlock() instanceof DoorBlock) || door.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER) {
                continue;
            }

            Direction ahead = door.getValue(DoorBlock.FACING);
            for (Direction out : List.of(ahead.getOpposite(), ahead)) {
                for (Direction side : List.of(ahead.getClockWise(), ahead.getCounterClockWise())) {
                    BlockPos p = near.relative(out).relative(side).immutable();
                    if (free(level, p)) {
                        return p;
                    }
                }
            }
        }

        return null;
    }

    private static boolean free(ServerLevel level, BlockPos p) {
        return level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir() && level.getFluidState(p).isEmpty()
            && Blocks.OAK_SIGN.defaultBlockState().canSurvive(level, p) && level.canSeeSky(p) && !Colonies.closed(level, p)
            && !spawnProtected(level, p) && level.getEntities(null, new AABB(p)).isEmpty();
    }

    /** Защита точки появления выделенного сервера: там ставят только операторы. */
    private static boolean spawnProtected(ServerLevel level, BlockPos p) {
        MinecraftServer server = level.getServer();
        int radius = server.getSpawnProtectionRadius();
        if (!server.isDedicatedServer() || level.dimension() != Level.OVERWORLD || radius <= 0) {
            return false;
        }

        BlockPos spawn = level.getSharedSpawnPos();
        return Math.max(Math.abs(p.getX() - spawn.getX()), Math.abs(p.getZ() - spawn.getZ())) <= radius;
    }

    void save(CompoundTag tag) {
        if (this.sign == null || this.world == null) {
            return;
        }

        CompoundTag sign = new CompoundTag();
        sign.putLong("At", this.sign.asLong());
        sign.putString("World", this.world.location().toString());
        sign.putString("Goal", this.goal);
        sign.putLong("Since", this.since);
        tag.put(SAVED, sign);
    }

    void load(CompoundTag tag) {
        CompoundTag sign = tag.getCompound(SAVED);
        ResourceLocation world = sign.contains("World") ? ResourceLocation.tryParse(sign.getString("World")) : null;
        this.sign = sign.contains("At") && world != null ? BlockPos.of(sign.getLong("At")) : null;
        this.world = world == null ? null : ResourceKey.create(Registries.DIMENSION, world);
        this.goal = sign.getString("Goal");
        this.since = sign.getLong("Since");
        // Загрузили - начатое дело уже не то: записку убрать на первом же тике.
        this.stale = this.sign != null;
        this.goneSince = -1L;
        this.lastWhere = null;
    }
}
