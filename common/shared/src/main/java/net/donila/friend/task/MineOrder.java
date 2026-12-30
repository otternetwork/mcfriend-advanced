package net.donila.friend.task;

import java.util.UUID;
import net.donila.friend.home.Landscape;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.InfestedBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Заказ «добудь N таких же блоков» по образцу из руки игрока. Только состояние заказа: что, сколько, сколько уже
 * добыто, где искать и кто попросил. Работу делает {@link MineOrderTask}; заказ живёт в NBT Бори и переживает
 * перезаход, сломанную кирку (ждёт новую, счёт не сбрасывается) и перерывы на еду, сон и разгрузку.
 *
 * <p>По мотивам Serj-Kir/mcfriend-remake {@code task/ЗаказДобычи} и MrGlany/myfriend-Borya-reborn
 * {@code ЗаказДобычи} (ожидание кирки с сохранённым счётом).
 */
public final class MineOrder {
    public static final String SAVED = "MineOrder";
    public static final int RADIUS = 48;
    public static final int DEPTH = 24;
    public static final int MOST = 128;
    private String block = "";
    private int want;
    private int mined;
    /** Сколько добыто с последнего start, помнится и после cancel; в сохранение не идёт. */
    private int minedSinceStart;
    /** Растёт с каждым start: отличает новый заказ от такого же прежнего; в сохранение не идёт. */
    private int number;
    private UUID asker;
    private BlockPos center;
    private boolean waitingTool;
    private boolean forCraft;

    public boolean active() {
        return this.want > 0 && this.mined < this.want && this.block() != null;
    }

    /** Новый заказ вместо прежнего. Ложь, если блок или число не годятся. */
    public boolean start(UUID asker, BlockPos center, Block block, int want) {
        if (asker == null || center == null || unfit(block.defaultBlockState()) != null || want < 1 || want > MOST) {
            return false;
        }

        this.block = BuiltInRegistries.BLOCK.getKey(block).toString();
        this.want = want;
        this.mined = 0;
        this.minedSinceStart = 0;
        this.number++;
        this.asker = asker;
        this.center = center.immutable();
        this.waitingTool = false;
        this.forCraft = false;
        return true;
    }

    /** Заказ добычи ради заказа на вещь (CraftSupply): молча, дроп остаётся в мешке, отдавать некому. */
    public boolean startForCraft(UUID asker, BlockPos center, Block block, int want) {
        if (!this.start(asker, center, block, want)) {
            return false;
        }

        this.forCraft = true;
        return true;
    }

    public boolean forCraft() {
        return this.forCraft;
    }

    public void cancel() {
        this.block = "";
        this.want = 0;
        this.mined = 0;
        this.asker = null;
        this.center = null;
        this.waitingTool = false;
        this.forCraft = false;
    }

    /** Засчитать добытые блоки. Истина, если заказ этим выполнен. */
    public boolean mined(int howMany) {
        if (!this.active() || howMany <= 0) {
            return false;
        }

        this.mined = Math.min(this.want, this.mined + howMany);
        this.minedSinceStart += howMany;
        return this.mined >= this.want;
    }

    public Block block() {
        return blockOf(this.block);
    }

    public String blockId() {
        return this.block;
    }

    public int want() {
        return this.want;
    }

    public int mined() {
        return this.mined;
    }

    public int minedSinceStart() {
        return this.minedSinceStart;
    }

    public int number() {
        return this.number;
    }

    public int left() {
        return Math.max(0, this.want - this.mined);
    }

    public UUID asker() {
        return this.asker;
    }

    public BlockPos center() {
        return this.center;
    }

    /** Ждёт инструмент: кирка сломалась или подходящего нет. Заказ при этом не пропадает и счёт не сбрасывается. */
    public boolean waitingTool() {
        return this.waitingTool;
    }

    public void waitingTool(boolean waiting) {
        this.waitingTool = waiting;
    }

    /** Подходит ли блок мира под заказ: тот же блок, а булыжник и глубинный булыжник берутся и из своего камня. */
    public boolean matches(BlockState state) {
        Block wanted = this.block();
        return wanted != null && source(wanted, state.getBlock());
    }

    public static boolean source(Block wanted, Block found) {
        if (wanted == found) {
            return true;
        }

        if (wanted == Blocks.COBBLESTONE && found == Blocks.STONE || wanted == Blocks.COBBLED_DEEPSLATE && found == Blocks.DEEPSLATE) {
            return true;
        }

        ResourceLocation wantedId = BuiltInRegistries.BLOCK.getKey(wanted);
        ResourceLocation foundId = BuiltInRegistries.BLOCK.getKey(found);
        if (!"minecraft".equals(wantedId.getNamespace()) || !"minecraft".equals(foundId.getNamespace()) || !wantedId.getPath().endsWith("_ore")) {
            return false;
        }

        // Руда и её глубинный вариант для заказа одно и то же.
        return foundId.getPath().equals("deepslate_" + wantedId.getPath()) || wantedId.getPath().equals("deepslate_" + foundId.getPath());
    }

    /** Блок-образец из предмета в руке, или null, если это не блок. */
    public static Block sample(ItemStack held) {
        return !held.isEmpty() && held.getItem() instanceof BlockItem item ? item.getBlock() : null;
    }

    /** Почему такой блок заказать нельзя (текст для серой кнопки колеса), или null, если можно. */
    public static String unfit(BlockState state) {
        Block block = state.getBlock();
        if (state.is(BlockTags.LOGS)) {
            return "Для брёвен есть «Добудь дерева»";
        }

        // Из построек он ничего не берёт (Landscape.built); булыжник добывает из камня (source).
        if (Landscape.built(state) && block != Blocks.COBBLESTONE && block != Blocks.COBBLED_DEEPSLATE) {
            return "Такой блок Боря не добывает";
        }

        if (state.isAir()
            || block instanceof LiquidBlock
            || block instanceof EntityBlock
            || block instanceof InfestedBlock
            || block instanceof CropBlock
            || state.is(BlockTags.BEDS)
            || block.defaultDestroyTime() < 0.0F) {
            return "Такой блок Боря не добывает";
        }

        return null;
    }

    public void save(CompoundTag nbt) {
        if (!this.active()) {
            return;
        }

        CompoundTag order = new CompoundTag();
        order.putString("block", this.block);
        order.putInt("want", this.want);
        order.putInt("mined", this.mined);
        order.putUUID("asker", this.asker);
        order.putLong("center", this.center.asLong());
        order.putBoolean("waitingTool", this.waitingTool);
        if (this.forCraft) {
            order.putBoolean("forCraft", true);
        }

        nbt.put(SAVED, order);
    }

    public void load(CompoundTag nbt) {
        this.cancel();
        if (!nbt.contains(SAVED, 10)) {
            return;
        }

        CompoundTag order = nbt.getCompound(SAVED);
        if (!order.hasUUID("asker") || !order.contains("center", 4)) {
            return;
        }

        Block saved = blockOf(order.getString("block"));
        int want = order.getInt("want");
        if (saved == null || !this.start(order.getUUID("asker"), BlockPos.of(order.getLong("center")), saved, want)) {
            this.cancel();
            return;
        }

        this.mined = Math.max(0, Math.min(this.want, order.getInt("mined")));
        this.waitingTool = order.getBoolean("waitingTool");
        this.forCraft = order.getBoolean("forCraft");
    }

    private static Block blockOf(String raw) {
        ResourceLocation id = ResourceLocation.tryParse(raw);
        return id != null && BuiltInRegistries.BLOCK.containsKey(id) ? BuiltInRegistries.BLOCK.get(id) : null;
    }
}
