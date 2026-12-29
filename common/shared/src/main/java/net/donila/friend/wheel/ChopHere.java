package net.donila.friend.wheel;

import java.util.List;
import net.donila.friend.wood.Request;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * «Руби тут»: заказ дров, где рубить только деревья в месте, на которое смотрит игрок (радиус
 * {@link Request#AREA_RADIUS}). Место берётся лучом с сервера в момент выбора, пакет колеса не меняется.
 * «Всё тут» - пока в месте есть деревья. Кончились деревья в месте - кончил и он, в другой лес не идёт.
 *
 * <p>По мотивам Velcheor137/borya_ai {@code client/PlacePicker} и места рубки в {@code wood/Request}; исходный код
 * DoNila.
 */
public final class ChopHere {
    public static final String CHOP = "руби_тут";
    public static final String TITLE = "Руби тут";
    static final double LOOK = 64.0;
    static final int[] HOW_MANY = new int[]{16, 32, 64};

    private ChopHere() {
    }

    /** Блок, на который смотрит игрок, не дальше 64 блоков, или null. */
    public static BlockPos look(ServerPlayer player) {
        HitResult hit = player.pick(LOOK, 1.0F, false);
        return hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK ? block.getBlockPos().immutable() : null;
    }

    /** Пункты «Руби тут» (16/32/64/«Всё тут») рядом с «Добудь дерева»; серый, если игрок никуда не смотрит. */
    static void answers(ServerPlayer player, List<WheelShow.Answer> answer) {
        if (look(player) == null) {
            answer.add(new WheelShow.Answer(CHOP, TITLE, false, "Посмотри на место, где рубить", Wheel.ASKED));
            return;
        }

        String folder = Wheel.ASKED + "/" + TITLE;
        for (int howMany : HOW_MANY) {
            answer.add(new WheelShow.Answer(CHOP + ":" + howMany, String.valueOf(howMany), true, "", folder));
        }

        answer.add(new WheelShow.Answer(CHOP + ":0", "Всё тут", true, "", folder));
    }

    static boolean isChoice(String id) {
        return id.startsWith(CHOP + ":");
    }

    /** Сколько выбрано; 0 - «Всё тут». */
    static int howMany(String id) {
        return Integer.parseInt(id.substring(CHOP.length() + 1));
    }
}
