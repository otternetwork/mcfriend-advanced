package net.donila.friend.task;

import java.util.UUID;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.home.HomeMemory;
import net.donila.friend.skills.MineProgress;
import net.donila.friend.wheel.Wheel;
import net.donila.friend.wood.Request;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Подзаказы заказа на вещь: чего нет ни в мешке, ни в сундуках и не сделать, он добывает сам - брёвна обычной рубкой
 * «себе» (они остаются в мешке или ложатся в сундук дома), камень, песок, гравий, землю и глину - заказом добычи
 * ({@link MineOrder} с пометкой «для заказа»: молча, дроп в мешок), руду и уголь - походом в свою шахту без
 * адресата (руда ложится в сундук дома). Потом заказ просто планирует заново: в счёт идёт только то, что
 * действительно оказалось в мешке и сундуках.
 *
 * <p>По мотивам MrGlany/myfriend-Borya-reborn {@code CraftWork} (сбор недостающего подзаказами, только реальный
 * прирост в мешке); исходный код DoNila.
 */
final class CraftSupply {
    static final int MOST = 64;

    private CraftSupply() {
    }

    /** Блок, который даёт эту вещь заказом добычи, или null. */
    static Block mineBlock(Item item) {
        if (item == Items.CLAY_BALL) {
            return Blocks.CLAY;
        }

        if (!(item instanceof BlockItem blockItem)) {
            return null;
        }

        Block block = blockItem.getBlock();
        BlockState state = block.defaultBlockState();
        boolean natural = block == Blocks.COBBLESTONE
            || block == Blocks.COBBLED_DEEPSLATE
            || block == Blocks.GRAVEL
            || block == Blocks.CLAY
            || state.is(BlockTags.BASE_STONE_OVERWORLD)
            || state.is(BlockTags.DIRT)
            || state.is(BlockTags.SAND);
        return natural && MineOrder.unfit(state) == null ? block : null;
    }

    /** Сколько блоков добыть ради howMany штук вещи (глина - 4 комка с блока). */
    static int blocksFor(Item item, int howMany) {
        return item == Items.CLAY_BALL ? (howMany + 3) / 4 : howMany;
    }

    /**
     * Цель похода в шахту за этой вещью, или null: алмазы, изумруды и прочее только попросить. Сырой меди поход не
     * приносит (медную руду он копает как камень, Route.breaks) - её тоже только попросить.
     */
    static OwnMine.Goal tripGoal(Item item) {
        if (item == Items.COAL || item == Items.RAW_IRON) {
            return OwnMine.Goal.TOP;
        } else if (item == Items.RAW_GOLD || item == Items.REDSTONE || item == Items.LAPIS_LAZULI) {
            return OwnMine.Goal.ALL;
        } else {
            return null;
        }
    }

    /** Нарубить брёвен себе ради заказа. Ложь - сейчас нельзя (уже рубит или идёт другое дело с деревом). */
    static boolean wood(BoryaEntity who, int howMany) {
        if (who.firewood() != null) {
            return false;
        }

        HomeMemory.Home home = who.home().home();
        BlockPos fromWhere = home == null ? who.blockPosition() : BlockPos.containing(home.x(), home.lower(), home.z());
        Request request = new Request(who.getUUID(), fromWhere);
        request.oneself = true;
        request.forOrder = true;
        request.orderedBy = who.craftOrder().askedBy();
        request.howMany = Math.max(4, Math.min(MOST, howMany));
        request.changesWas = who.stockTree().changes();
        who.firewood(request);
        request.goFromWhere = who.position();
        McFriend.LOGGER.info("Боря: заказ — иду рубить себе {} брёвен", request.howMany);
        return true;
    }

    /** Почему заказом добычи этот блок сейчас не взять (нет кирки, нет навыка, занят), или пустая строка. */
    static String mineCannot(BoryaEntity who, Block block) {
        BlockState state = block.defaultBlockState();
        if (who.mineOrder().active()) {
            return "Боря занят другим поручением";
        } else if (MineOrderTask.pickaxeNotLearned(state)) {
            return "Боря ещё не умеет копать киркой";
        } else if (!MineOrderTask.hasTool(who, state)) {
            return "Боре нечем добыть такой блок";
        } else {
            return "";
        }
    }

    static boolean mine(BoryaEntity who, Block block, int howMany) {
        int want = Math.max(1, Math.min(MineOrder.MOST, howMany));
        UUID giver = who.craftOrder().askedBy() != null ? who.craftOrder().askedBy() : who.getUUID();
        if (!mineCannot(who, block).isEmpty() || !who.mineOrder().startForCraft(giver, who.blockPosition(), block, want)) {
            return false;
        }

        McFriend.LOGGER.info("Боря: заказ — добуду для него {} × {}", block, want);
        return true;
    }

    /** Почему в шахту за рудой сейчас не пойти, или пустая строка. Без дома руду некуда принести - только просить. */
    static String tripCannot(BoryaEntity who) {
        if (!MineProgress.take("сам")) {
            return "Боря ещё не ходит в шахту сам";
        } else if (who.home().home() == null) {
            return "Дома нет";
        } else if (Colonies.closedTo(who, who.craftOrder().askedBy(), mineAt(who))) {
            // Иначе он ждал бы у закрытой земли поход, за который не возьмётся: лучше сразу попросить руду.
            return "Земля колонии закрыта давшему заказ";
        } else {
            return Wheel.inMineCannot(who);
        }
    }

    private static BlockPos mineAt(BoryaEntity who) {
        return who.ownMine().exists() ? who.ownMine().entrance() : who.blockPosition();
    }

    static boolean trip(BoryaEntity who, ServerLevel world3, OwnMine.Goal goal) {
        if (!tripCannot(who).isEmpty() || who.ownMine().waitRain() || Wood.rain(world3, who)) {
            return false;
        }

        OwnMine.prepareTorchesFromBag(who);
        // Без адресата: руду он принесёт в сундук дома, а не отдаст игроку.
        Wheel.inMineIWillGo(who, null, world3.getGameTime(), goal);
        McFriend.LOGGER.info("Боря: заказ — иду в шахту за рудой ({})", goal);
        return true;
    }

    /** Идёт ли ещё подзаказ этого вида. */
    static boolean running(BoryaEntity who, String sub) {
        return switch (sub) {
            case CraftOrder.SUB_WOOD -> who.firewood() != null && who.firewood().forOrder;
            case CraftOrder.SUB_MINE -> who.mineOrder().active() && who.mineOrder().forCraft() && !who.mineOrder().waitingTool();
            case CraftOrder.SUB_TRIP -> who.ownMine().inTrip();
            default -> false;
        };
    }

    /**
     * Дело заказа: сам заказ или его идущий подзаказ (рубка, добыча). Отмена заказа бросает только такое дело, а не
     * «Поесть» или другое своё. Поход в шахту сюда не входит (его отмена не прерывает).
     */
    static boolean orderTask(BoryaEntity who, String sub, Task current) {
        if (current instanceof CraftOrderTask) {
            return true;
        } else if (current instanceof Wood) {
            return CraftOrder.SUB_WOOD.equals(sub) && running(who, sub);
        } else if (current instanceof MineOrderTask) {
            return CraftOrder.SUB_MINE.equals(sub) && running(who, sub);
        } else {
            return false;
        }
    }

    /** Отменить подзаказ вместе с заказом. Поход в шахту не прерывается: руда всё равно ляжет в сундук. */
    static void cancel(BoryaEntity who, String sub) {
        if (CraftOrder.SUB_WOOD.equals(sub) && who.firewood() != null && who.firewood().forOrder) {
            who.firewood().forOrder = false;
            who.firewood().throwName = "хватит";
        } else if (CraftOrder.SUB_MINE.equals(sub) && who.mineOrder().forCraft()) {
            who.mineOrder().cancel();
        }
    }
}
