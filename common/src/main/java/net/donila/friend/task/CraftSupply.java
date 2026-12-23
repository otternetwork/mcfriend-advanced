package net.donila.friend.task;

import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.home.HomeMemory;
import net.donila.friend.skills.MineProgress;
import net.donila.friend.wheel.Wheel;
import net.donila.friend.wood.Request;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * Подзаказы заказа на вещь: чего нет ни в мешке, ни в сундуках и не сделать, он добывает сам - брёвна обычной рубкой
 * «себе» (они остаются в мешке или ложатся в сундук дома), руду и уголь - походом в свою шахту без адресата (руда
 * ложится в сундук дома). Потом заказ просто планирует заново: в счёт идёт только то, что действительно оказалось
 * в мешке и сундуках. В 1.20.1 камень, песок, гравий, землю и глину он ещё добывает заказом добычи (MineOrder с
 * пометкой «для заказа»); в 1.21.1 заказа добычи пока нет, и такие вещи он просит у игроков.
 *
 * <p>По мотивам MrGlany/myfriend-Borya-reborn {@code CraftWork} (сбор недостающего подзаказами, только реальный
 * прирост в мешке); исходный код DoNila.
 */
final class CraftSupply {
    static final int MOST = 64;

    private CraftSupply() {
    }

    /** Цель похода в шахту за этой вещью, или null: алмазы, изумруды и прочее только попросить. */
    static OwnMine.Goal tripGoal(Item item) {
        if (item == Items.COAL || item == Items.RAW_IRON || item == Items.RAW_COPPER) {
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
        request.howMany = Math.max(4, Math.min(MOST, howMany));
        request.changesWas = who.stockTree().changes();
        who.firewood(request);
        request.goFromWhere = who.position();
        McFriend.LOGGER.info("Боря: заказ — иду рубить себе {} брёвен", request.howMany);
        return true;
    }

    /** Почему в шахту за рудой сейчас не пойти, или пустая строка. Без дома руду некуда принести - только просить. */
    static String tripCannot(BoryaEntity who) {
        if (!MineProgress.take("сам")) {
            return "Боря ещё не ходит в шахту сам";
        } else if (who.home().home() == null) {
            return "Дома нет";
        } else {
            return Wheel.inMineCannot(who);
        }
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
            case CraftOrder.SUB_TRIP -> who.ownMine().inTrip();
            default -> false;
        };
    }

    /** Отменить подзаказ вместе с заказом. Поход в шахту не прерывается: руда всё равно ляжет в сундук. */
    static void cancel(BoryaEntity who, String sub) {
        if (CraftOrder.SUB_WOOD.equals(sub) && who.firewood() != null && who.firewood().forOrder) {
            who.firewood().forOrder = false;
            who.firewood().throwName = "хватит";
        }
    }
}
